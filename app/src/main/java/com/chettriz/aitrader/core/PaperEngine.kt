package com.chettriz.aitrader.core

import java.util.UUID

enum class DeploymentStatus { RUNNING, PAUSED, STOPPED }

enum class TradeMode { PAPER, LIVE }

/**
 * A deployed strategy instance. [rule] is the live entry rule; its
 * [Indicators.mirrored] form is the opposite-signal exit / short entry in
 * LONG_SHORT mode (same convention as [BacktestEngine]).
 */
data class Deployment(
    val id: String,
    val strategyId: String,
    val strategyName: String,
    val symbol: String,
    val timeframe: String,
    val mode: TradeMode,
    val brokerId: String,
    val status: DeploymentStatus,
    val capital: Double,
    val qty: Int,
    val direction: Direction,
    val slPct: Double,
    val tpPct: Double,
    val trailingPct: Double,
    val rule: Rule,
    val deployedAt: Long,
    val note: String = "",
)

/**
 * An open paper position. [side] is "LONG" or "SHORT". [slPrice] / [tpPrice] of 0.0
 * means "not set". [highest] / [lowest] track the most favourable extremes seen
 * since entry and drive the trailing stop.
 */
data class OpenPosition(
    val id: String,
    val deploymentId: String,
    val strategyName: String,
    val symbol: String,
    val side: String,
    val entryPrice: Double,
    val qty: Int,
    val entryTime: Long,
    val highest: Double,
    val lowest: Double,
    val slPrice: Double,
    val tpPrice: Double,
)

sealed class EngineEvent {
    data class Opened(val position: OpenPosition) : EngineEvent()
    data class Closed(val trade: ClosedTrade) : EngineEvent()
}

/**
 * In-memory paper-trading engine driven by a UI ticker loop (tick every ~2.5s).
 *
 * Buffer model (deliberately simple and deterministic): each symbol has a candle
 * buffer. Seeded buffers are used as-is. Each [onTick] either folds the tick into
 * the last candle (9 out of 10 ticks) or appends a fresh candle (every 10th tick),
 * so indicator warm-up from the seed is preserved while new bars still form.
 * Unknown symbols are auto-seeded with [SyntheticMarket] candles.
 *
 * Entry/exit semantics mirror [BacktestEngine]: the rule (or its mirror for shorts
 * in LONG_SHORT) is evaluated on the last candle index each tick while flat; fills
 * happen at the tick price. While in a position, SL/TP/trailing are checked against
 * the tick price (trailing applies immediately from the favourable extreme, with no
 * separate activation threshold beyond price having moved past entry), and in
 * LONG_SHORT the mirrored rule is the opposite-signal exit. Charges are a flat
 * 2.0 per side (4.0 per round trip) deducted in [ClosedTrade.pnl].
 * PAUSED / STOPPED deployments are inert: [onTick] returns the position unchanged.
 */
class PaperEngine {

    private val buffers = HashMap<String, MutableList<Candle>>()
    private val tickCounts = HashMap<String, Int>()

    @Synchronized
    fun seed(symbol: String, candles: List<Candle>) {
        val key = symbol.uppercase()
        buffers[key] = candles.toMutableList()
        tickCounts[key] = 0
    }

    @Synchronized
    fun candles(symbol: String): List<Candle> {
        val key = symbol.uppercase()
        val existing = buffers[key]
        if (existing != null) return existing.toList()
        val seeded = SyntheticMarket.candles(key)
        buffers[key] = seeded.toMutableList()
        tickCounts[key] = 0
        return seeded
    }

    private fun bufferFor(symbol: String): MutableList<Candle> {
        val key = symbol.uppercase()
        val existing = buffers[key]
        if (existing != null && existing.isNotEmpty()) return existing
        val created = SyntheticMarket.candles(key).toMutableList()
        buffers[key] = created
        tickCounts[key] = 0
        return created
    }

    private fun foldTick(buffer: MutableList<Candle>, symbolKey: String, price: Double, timeMs: Long) {
        val count = (tickCounts[symbolKey] ?: 0) + 1
        tickCounts[symbolKey] = count
        val last = buffer.last()
        if (count % 10 == 0) {
            buffer.add(
                Candle(
                    time = timeMs,
                    open = last.close,
                    high = price,
                    low = price,
                    close = price,
                    volume = last.volume,
                ),
            )
        } else {
            buffer[buffer.lastIndex] = SyntheticMarket.candleFromTick(last, price, timeMs)
        }
        // Keep the buffer bounded for long-running tickers.
        while (buffer.size > 600) buffer.removeAt(0)
    }

    /**
     * Processes one tick for deployment [d] (which holds [position], or null).
     * Returns the position to keep (null if flat) plus any events (Opened / Closed).
     * Check [EngineEvent.Closed] trades for PnL; charges are already deducted.
     */
    @Synchronized
    fun onTick(
        d: Deployment,
        position: OpenPosition?,
        price: Double,
        timeMs: Long,
    ): Pair<OpenPosition?, List<EngineEvent>> {
        if (d.status != DeploymentStatus.RUNNING) return position to emptyList()
        if (price <= 0.0 || !price.isFinite()) return position to emptyList()

        val buffer = bufferFor(d.symbol)
        foldTick(buffer, d.symbol.uppercase(), price, timeMs)
        val lastIndex = buffer.lastIndex
        val mirror = Indicators.mirrored(d.rule)
        val events = ArrayList<EngineEvent>()

        fun open(sideSign: Int): OpenPosition {
            val side = if (sideSign > 0) "LONG" else "SHORT"
            val pos = OpenPosition(
                id = "pos-" + UUID.randomUUID().toString(),
                deploymentId = d.id,
                strategyName = d.strategyName,
                symbol = d.symbol,
                side = side,
                entryPrice = price,
                qty = d.qty.coerceAtLeast(1),
                entryTime = timeMs,
                highest = price,
                lowest = price,
                slPrice = if (d.slPct > 0) price * (1 - sideSign * d.slPct / 100.0) else 0.0,
                tpPrice = if (d.tpPct > 0) price * (1 + sideSign * d.tpPct / 100.0) else 0.0,
            )
            events.add(EngineEvent.Opened(pos))
            return pos
        }

        fun close(pos: OpenPosition, reason: String): ClosedTrade {
            val sideSign = if (pos.side == "LONG") 1 else -1
            val pnl = sideSign * (price - pos.entryPrice) * pos.qty - 2 * PAPER_CHARGE_PER_SIDE
            return ClosedTrade(
                id = "paper-" + UUID.randomUUID().toString(),
                strategyId = d.strategyId,
                strategyName = d.strategyName,
                symbol = d.symbol,
                side = pos.side,
                entryTime = pos.entryTime,
                exitTime = timeMs,
                entryPrice = pos.entryPrice,
                exitPrice = price,
                qty = pos.qty,
                pnl = pnl,
                reason = reason,
            )
        }

        if (position == null) {
            val longOk = d.direction == Direction.LONG_ONLY || d.direction == Direction.LONG_SHORT
            val shortOk = d.direction == Direction.SHORT_ONLY || d.direction == Direction.LONG_SHORT
            val pos = when {
                longOk && Indicators.evaluate(d.rule, buffer, lastIndex) -> open(1)
                shortOk && d.direction == Direction.LONG_SHORT &&
                    Indicators.evaluate(mirror, buffer, lastIndex) -> open(-1)
                shortOk && d.direction == Direction.SHORT_ONLY &&
                    Indicators.evaluate(d.rule, buffer, lastIndex) -> open(-1)
                else -> null
            }
            return pos to events
        }

        // Position open: update extremes + trailing, then check exits on this tick.
        val isLong = position.side == "LONG"
        val sideSign = if (isLong) 1 else -1
        var highest = if (isLong) maxOf(position.highest, price) else position.highest
        var lowest = if (isLong) position.lowest else minOf(position.lowest, price)
        var sl = position.slPrice
        var slFromTrail = false
        if (d.trailingPct > 0) {
            val favourable = if (isLong) highest > position.entryPrice else lowest < position.entryPrice
            if (favourable) {
                val extreme = if (isLong) highest else lowest
                val trail = extreme * (1 - sideSign * d.trailingPct / 100.0)
                if (isLong) {
                    if (sl == 0.0 || trail > sl) {
                        sl = trail
                        slFromTrail = true
                    }
                } else {
                    if (sl == 0.0 || trail < sl) {
                        sl = trail
                        slFromTrail = true
                    }
                }
            }
        }
        // If the stored SL already came from trailing in an earlier tick, keep that
        // classification: a trail-tightened SL on the long side sits at/above entry.
        if (!slFromTrail && d.trailingPct > 0) {
            slFromTrail = if (isLong) sl > 0.0 && sl >= position.entryPrice && highest > position.entryPrice
            else sl > 0.0 && sl <= position.entryPrice && lowest < position.entryPrice
        }

        val hitSl = sl > 0.0 && if (isLong) price <= sl else price >= sl
        val tp = position.tpPrice
        val hitTp = tp > 0.0 && if (isLong) price >= tp else price <= tp
        val oppositeSignal = d.direction == Direction.LONG_SHORT &&
            Indicators.evaluate(mirror, buffer, lastIndex)

        val updated = position.copy(highest = highest, lowest = lowest, slPrice = sl)

        return when {
            hitSl -> {
                events.add(EngineEvent.Closed(close(updated, if (slFromTrail) "TRAIL" else "SL")))
                null to events
            }
            hitTp -> {
                events.add(EngineEvent.Closed(close(updated, "TP")))
                null to events
            }
            oppositeSignal -> {
                events.add(EngineEvent.Closed(close(updated, "SIGNAL")))
                null to events
            }
            else -> updated to events
        }
    }

    companion object {
        const val PAPER_CHARGE_PER_SIDE = 2.0
    }
}
