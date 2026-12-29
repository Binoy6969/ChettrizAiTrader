package com.chettriz.aitrader.core

import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Backtest outcome. [equityCurve] starts at the strategy capital and gains one point
 * per closed trade (capital + cumulative realized PnL). [grossLoss] is a positive
 * magnitude. [winRate] is in percent (0..100). [sharpeApprox] is the per-trade
 * mean/std * sqrt(trades) (0 when fewer than 2 trades or zero variance).
 * [benchmarkPct] is buy-and-hold close-to-close change over the same candle window
 * (in percent) and [alphaPct] = [returnPct] - [benchmarkPct].
 */
data class BacktestResult(
    val netPnl: Double,
    val returnPct: Double,
    val trades: List<ClosedTrade>,
    val winRate: Double,
    val maxDrawdownPct: Double,
    val sharpeApprox: Double,
    val equityCurve: List<Double>,
    val grossProfit: Double,
    val grossLoss: Double,
    val totalTrades: Int,
    val grossPnl: Double = 0.0,
    val totalCharges: Double = 0.0,
    val sharpe: Double = 0.0,
    val sortino: Double = 0.0,
    val profitFactor: Double = 0.0,
    val expectancy: Double = 0.0,
    val monteCarloMedian: Double = 0.0,
    val monteCarloP5: Double = 0.0,
    val benchmarkPct: Double = 0.0,
    val alphaPct: Double = 0.0,
)

/**
 * Deterministic next-bar backtester over the strategy's single [Rule].
 *
 * Semantics (documented because the UI lane relies on them):
 * - Entry signals are evaluated at a candle's close and filled at the **next candle's
 *   open**, adjusted by slippage (buys pay up, sells receive less). Exit signals
 *   (LONG_SHORT opposite signal only, see below) likewise fill at the next open.
 * - Direction filter: LONG_ONLY only takes long entries, SHORT_ONLY only short,
 *   LONG_SHORT takes the rule as the long entry and the [Indicators.mirrored] rule as
 *   the short entry / opposite-signal exit.
 * - In LONG_ONLY / SHORT_ONLY there is **no** signal exit: positions leave only via
 *   SL / TP / trailing / end-of-data. In LONG_SHORT, the mirrored rule while in a
 *   position queues an exit at the next open (reason "SIGNAL").
 * - SL / TP / trailing are checked intrabar against high/low, conservatively:
 *   if a bar touches both SL and TP, the SL is assumed to hit first. Trailing only
 *   engages once price has moved favourably beyond entry; the trail ratchets the
 *   stop (reason "TRAIL" when the trailing stop is what fires).
 * - Quantity is fixed ([Strategy.qty], coerced to at least 1). Charges use
 *   [IndianCharges] per round trip (futures for NIFTY-family symbols, else equity
 *   intraday) on absolute buy/sell values; [chargePerSide] is kept for API compat.
 *   A bar opening beyond the stop fills the stop at that bar's open. The trailing
 *   stop only uses prior bars' extremes (updated after intrabar exit checks).
 *   [BacktestResult.maxDrawdownPct] is computed on the per-bar mark-to-market
 *   equity curve (capital + realized + unrealized at close).
 * - A still-open position at the end is force-closed at the last close (reason "END").
 * - Fewer than 30 candles -> a zero result whose equityCurve is just the start capital.
 */
object BacktestEngine {

    private val FUTURES_SYMBOLS = setOf("NIFTY", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY")

    fun run(
        s: Strategy,
        candles: List<Candle>,
        chargePerSide: Double = 2.0,
        slippagePct: Double = 0.02,
    ): BacktestResult {
        val capital = s.capital
        val zero = BacktestResult(
            netPnl = 0.0,
            returnPct = 0.0,
            trades = emptyList(),
            winRate = 0.0,
            maxDrawdownPct = 0.0,
            sharpeApprox = 0.0,
            equityCurve = listOf(capital),
            grossProfit = 0.0,
            grossLoss = 0.0,
            totalTrades = 0,
        )
        if (candles.size < 30) return zero

        val qty = s.qty.coerceAtLeast(1)
        val mirrorRule = Indicators.mirrored(s.rule)

        // Precompute every series the rule (or its mirror) needs, once.
        val seriesCache = HashMap<Pair<SeriesKind, Int>, List<Double?>>()
        fun ser(kind: SeriesKind, period: Int): List<Double?> =
            seriesCache.getOrPut(kind to period) { Indicators.series(candles, kind, period) }

        fun eval(rule: Rule, index: Int): Boolean {
            if (rule.conditions.isEmpty()) return false
            fun condTrue(c: Condition): Boolean {
                val left = ser(c.leftKind, c.leftPeriod)
                val rNow: Double?
                val rPrev: Double?
                if (c.rightKind == null) {
                    rNow = c.rightValue
                    rPrev = c.rightValue
                } else {
                    val right = ser(c.rightKind, c.rightPeriod)
                    rNow = right.getOrNull(index)
                    rPrev = right.getOrNull(index - 1)
                }
                return Indicators.compare(
                    left.getOrNull(index), left.getOrNull(index - 1), rNow, rPrev, c.op,
                )
            }
            return when (rule.combine) {
                Combine.AND -> rule.conditions.all { condTrue(it) }
                Combine.OR -> rule.conditions.any { condTrue(it) }
            }
        }

        fun fill(price: Double, sideSign: Int): Double = price * (1 + slippagePct / 100.0 * sideSign)

        val trades = ArrayList<ClosedTrade>()
        val equityCurve = ArrayList<Double>()
        equityCurve.add(capital)
        val mtmEquity = ArrayList<Double>()
        var realized = 0.0
        var grossPnlTotal = 0.0
        var totalChargesAcc = 0.0

        var posSide = 0 // +1 long, -1 short, 0 flat
        var posEntry = 0.0
        var posEntryTime = 0L
        var posSl = Double.NaN
        var posTp = Double.NaN
        var posBest = 0.0 // most favourable extreme (highest for long, lowest for short)
        var slIsTrail = false
        var pendingEntry = 0 // side to enter at next open
        var pendingExit = false // exit at next open on opposite signal

        fun chargeFor(entry: Double, exit: Double): Double {
            val buyValue = abs(entry) * qty
            val sellValue = abs(exit) * qty
            val sym = s.symbol.trim().uppercase()
            val bd = if (sym in FUTURES_SYMBOLS) {
                IndianCharges.futures(buyValue, sellValue)
            } else {
                IndianCharges.equityIntraday(buyValue, sellValue)
            }
            return bd.total
        }

        fun closeAt(index: Int, rawPrice: Double, reason: String) {
            val exitPrice = fill(rawPrice, -posSide)
            val gross = posSide * (exitPrice - posEntry) * qty
            // Round-trip Indian charges (chargePerSide kept for API compat, no longer used).
            @Suppress("UNUSED_EXPRESSION")
            chargePerSide
            val charge = chargeFor(posEntry, exitPrice)
            val pnl = gross - charge
            grossPnlTotal += gross
            totalChargesAcc += charge
            realized += pnl
            trades.add(
                ClosedTrade(
                    id = "BT-" + UUID.randomUUID().toString(),
                    strategyId = s.id,
                    strategyName = s.name,
                    symbol = s.symbol,
                    side = if (posSide > 0) "LONG" else "SHORT",
                    entryTime = posEntryTime,
                    exitTime = candles[index].time,
                    entryPrice = posEntry,
                    exitPrice = exitPrice,
                    qty = qty,
                    pnl = pnl,
                    reason = reason,
                ),
            )
            equityCurve.add(capital + realized)
            posSide = 0
            posSl = Double.NaN
            posTp = Double.NaN
            slIsTrail = false
        }

        for (i in candles.indices) {
            val c = candles[i]

            // 1) Fill a queued exit at this open (opposite signal from previous bar).
            if (pendingExit && posSide != 0) {
                pendingExit = false
                closeAt(i, c.open, "SIGNAL")
            }

            // 2) Fill a queued entry at this open.
            if (pendingEntry != 0 && posSide == 0) {
                val side = pendingEntry
                pendingEntry = 0
                posSide = side
                posEntry = fill(c.open, side)
                posEntryTime = c.time
                posBest = posEntry
                slIsTrail = false
                posSl = if (s.slPct > 0) posEntry * (1 - side * s.slPct / 100.0) else Double.NaN
                posTp = if (s.tpPct > 0) posEntry * (1 + side * s.tpPct / 100.0) else Double.NaN
            }

            // 3) Intrabar SL/TP for an open position (SL wins ties). The trailing
            // level used here was computed from PRIOR bars only (no look-ahead);
            // this bar's extreme updates the trail AFTER the exit checks.
            if (posSide != 0) {
                val side = posSide
                val hitSl = !posSl.isNaN() && ((side > 0 && c.low <= posSl) || (side < 0 && c.high >= posSl))
                val hitTp = !posTp.isNaN() && ((side > 0 && c.high >= posTp) || (side < 0 && c.low <= posTp))
                if (hitSl) {
                    // Gap-through: bar opened beyond the stop -> fill at the open.
                    val gapThrough = if (side > 0) c.open < posSl else c.open > posSl
                    closeAt(i, if (gapThrough) c.open else posSl, if (slIsTrail) "TRAIL" else "SL")
                } else if (hitTp) {
                    closeAt(i, posTp, "TP")
                }
                if (posSide != 0) {
                    posBest = if (side > 0) max(posBest, c.high) else min(posBest, c.low)
                    if (s.trailingPct > 0) {
                        val favourable = if (side > 0) posBest > posEntry else posBest < posEntry
                        if (favourable) {
                            val trail = posBest * (1 - side * s.trailingPct / 100.0)
                            if (side > 0) {
                                if (posSl.isNaN() || trail > posSl) {
                                    posSl = trail
                                    slIsTrail = true
                                }
                            } else {
                                if (posSl.isNaN() || trail < posSl) {
                                    posSl = trail
                                    slIsTrail = true
                                }
                            }
                        }
                    }
                }
            }

            // Mark-to-market equity at this close (capital + realized + unrealized).
            val unrealized = if (posSide != 0) posSide * (c.close - posEntry) * qty else 0.0
            mtmEquity.add(capital + realized + unrealized)

            // 4) Evaluate signals at this close for the next bar.
            if (i == candles.lastIndex) break
            if (posSide == 0 && pendingEntry == 0 && !pendingExit) {
                val longOk = s.direction == Direction.LONG_ONLY || s.direction == Direction.LONG_SHORT
                val shortOk = s.direction == Direction.SHORT_ONLY || s.direction == Direction.LONG_SHORT
                if (longOk && eval(s.rule, i)) {
                    pendingEntry = 1
                } else if (shortOk && s.direction == Direction.LONG_SHORT && eval(mirrorRule, i)) {
                    pendingEntry = -1
                } else if (shortOk && s.direction == Direction.SHORT_ONLY && eval(s.rule, i)) {
                    pendingEntry = -1
                }
            } else if (posSide != 0 && s.direction == Direction.LONG_SHORT && !pendingExit) {
                if (eval(mirrorRule, i)) pendingExit = true
            }
        }

        if (posSide != 0) {
            closeAt(candles.lastIndex, candles.last().close, "END")
        }

        val wins = trades.count { it.pnl > 0 }
        val grossProfit = trades.filter { it.pnl > 0 }.sumOf { it.pnl }
        val grossLoss = trades.filter { it.pnl < 0 }.sumOf { abs(it.pnl) }
        val total = trades.size
        val winRate = if (total > 0) 100.0 * wins / total else 0.0
        val returnPct = if (capital != 0.0) realized / capital * 100 else 0.0

        // Buy-and-hold benchmark over the same candle window passed in, plus alpha.
        val firstClose = candles.first().close
        val lastClose = candles.last().close
        val benchmarkRaw = if (firstClose.isFinite() && firstClose != 0.0 && lastClose.isFinite()) {
            (lastClose / firstClose - 1.0) * 100.0
        } else {
            0.0
        }
        val benchmarkPct = if (benchmarkRaw.isFinite()) benchmarkRaw else 0.0
        val alphaRaw = returnPct - benchmarkPct
        val alphaPct = if (alphaRaw.isFinite()) alphaRaw else 0.0

        // maxDrawdownPct is now computed on the per-bar mark-to-market equity curve.
        val maxDdPct = BacktestMetrics.maxDrawdownPct(mtmEquity)
        val tradePnls = trades.map { it.pnl }
        val mc = MonteCarlo.run(tradePnls)

        val sharpe = if (total > 1) {
            val mean = realized / total
            var variance = 0.0
            for (t in trades) {
                val d = t.pnl - mean
                variance += d * d
            }
            variance /= (total - 1)
            if (variance > 0) mean / sqrt(variance) * sqrt(total.toDouble()) else 0.0
        } else {
            0.0
        }

        return BacktestResult(
            netPnl = realized,
            returnPct = returnPct,
            trades = trades,
            winRate = winRate,
            maxDrawdownPct = maxDdPct,
            sharpeApprox = if (sharpe.isFinite()) sharpe else 0.0,
            equityCurve = equityCurve,
            grossProfit = grossProfit,
            grossLoss = grossLoss,
            totalTrades = total,
            grossPnl = grossPnlTotal,
            totalCharges = totalChargesAcc,
            sharpe = BacktestMetrics.sharpe(mtmEquity),
            sortino = BacktestMetrics.sortino(mtmEquity),
            profitFactor = BacktestMetrics.profitFactor(tradePnls),
            expectancy = BacktestMetrics.expectancy(tradePnls),
            monteCarloMedian = mc.medianPnl,
            monteCarloP5 = mc.p5Pnl,
            benchmarkPct = benchmarkPct,
            alphaPct = alphaPct,
        )
    }
}
