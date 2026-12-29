package com.chettriz.aitrader.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Performance metrics over equity curves and trade PnL lists. Pure JVM.
 * All functions are zero-safe: empty/insufficient/zero-variance input returns 0.0.
 * Sharpe/Sortino are computed on per-step returns of the equity list and annualised
 * with [periodsPerYear] (252 trading days by default).
 */
object BacktestMetrics {

    private fun returns(equity: List<Double>): List<Double> {
        if (equity.size < 2) return emptyList()
        val out = ArrayList<Double>(equity.size - 1)
        for (i in 1 until equity.size) {
            val prev = equity[i - 1]
            out.add(if (prev == 0.0) 0.0 else equity[i] / prev - 1.0)
        }
        return out
    }

    /** Annualised Sharpe of per-step equity returns vs [rfAnnual]. 0 on flat/short input. */
    fun sharpe(equity: List<Double>, rfAnnual: Double = 0.07, periodsPerYear: Int = 252): Double {
        val rets = returns(equity).filter { it.isFinite() }
        if (rets.size < 2 || periodsPerYear <= 0) return 0.0
        val rfPer = rfAnnual / periodsPerYear
        val mean = rets.average()
        var variance = 0.0
        for (r in rets) variance += (r - mean) * (r - mean)
        variance /= (rets.size - 1)
        val sd = sqrt(variance)
        if (sd == 0.0 || !sd.isFinite()) return 0.0
        val v = (mean - rfPer) / sd * sqrt(periodsPerYear.toDouble())
        return if (v.isFinite()) v else 0.0
    }

    /** Annualised Sortino; downside deviation over all returns. 0 if no downside variance. */
    fun sortino(equity: List<Double>, rfAnnual: Double = 0.07, periodsPerYear: Int = 252): Double {
        val rets = returns(equity).filter { it.isFinite() }
        if (rets.size < 2 || periodsPerYear <= 0) return 0.0
        val rfPer = rfAnnual / periodsPerYear
        val mean = rets.average()
        var variance = 0.0
        for (r in rets) variance += (r - mean) * (r - mean)
        if (variance == 0.0) return 0.0 // flat series: zero-safe per contract
        var downside = 0.0
        for (r in rets) {
            val d = min(0.0, r - rfPer)
            downside += d * d
        }
        downside /= rets.size
        val dd = sqrt(downside)
        if (dd == 0.0 || !dd.isFinite()) return 0.0
        val v = (mean - rfPer) / dd * sqrt(periodsPerYear.toDouble())
        return if (v.isFinite()) v else 0.0
    }

    /** Maximum peak-to-trough drawdown of [equity] in percent (0..100). */
    fun maxDrawdownPct(equity: List<Double>): Double {
        if (equity.isEmpty()) return 0.0
        var peak = equity[0]
        var maxDd = 0.0
        for (v in equity) {
            if (v > peak) peak = v
            if (peak > 0) {
                val dd = (peak - v) / peak * 100.0
                if (dd > maxDd) maxDd = dd
            }
        }
        return if (maxDd.isFinite()) maxDd else 0.0
    }

    /** Gross profit / gross loss magnitude. 0 when there are no losses or no trades. */
    fun profitFactor(tradePnls: List<Double>): Double {
        if (tradePnls.isEmpty()) return 0.0
        var grossWin = 0.0
        var grossLoss = 0.0
        for (p in tradePnls) {
            if (p > 0) grossWin += p else if (p < 0) grossLoss += -p
        }
        if (grossLoss == 0.0) return 0.0
        val v = grossWin / grossLoss
        return if (v.isFinite()) v else 0.0
    }

    /** Mean trade PnL. 0 on empty input. */
    fun expectancy(tradePnls: List<Double>): Double {
        if (tradePnls.isEmpty()) return 0.0
        val v = tradePnls.average()
        return if (v.isFinite()) v else 0.0
    }

    /** Win rate in percent (0..100), matching [BacktestResult.winRate] convention. */
    fun winRate(tradePnls: List<Double>): Double {
        if (tradePnls.isEmpty()) return 0.0
        val wins = tradePnls.count { it > 0 }
        return 100.0 * wins / tradePnls.size
    }
}

/** Monte-Carlo bootstrap outcome: distribution of total PnL over resampled trade series. */
data class McResult(
    val medianPnl: Double,
    val p5Pnl: Double,
    val p95Pnl: Double,
    val runs: Int,
)

/**
 * Bootstrap Monte-Carlo: each run resamples `tradePnls.size` trades WITH replacement
 * and sums them. Deterministic for a given [seed] via `kotlin.random.Random(seed)`.
 * Empty input -> all-zero result (runs echoes the requested count).
 */
object MonteCarlo {

    fun run(tradePnls: List<Double>, runs: Int = 300, seed: Long = 42): McResult {
        if (tradePnls.isEmpty() || runs <= 0) return McResult(0.0, 0.0, 0.0, runs.coerceAtLeast(0))
        val rng = Random(seed)
        val n = tradePnls.size
        val totals = DoubleArray(runs)
        for (r in 0 until runs) {
            var sum = 0.0
            repeat(n) { sum += tradePnls[rng.nextInt(n)] }
            totals[r] = sum
        }
        totals.sort()
        fun pct(p: Double): Double {
            val idx = (p * (runs - 1)).roundToInt()
            return totals[idx.coerceIn(0, runs - 1)]
        }
        return McResult(medianPnl = pct(0.5), p5Pnl = pct(0.05), p95Pnl = pct(0.95), runs = runs)
    }
}

private fun Double.roundToInt(): Int = kotlin.math.round(this).toInt()

/**
 * Zerodha-like Indian brokerage charges for one round trip.
 *
 * Rates:
 * - Brokerage: intraday equity & futures 0.03% capped at ₹20 per order per side;
 *   delivery equity ₹0; options 0.03% capped at ₹20 per order per side (Zerodha F&O flat cap).
 *   Wait: options brokerage follows the same 0.03%/₹20 cap rule as futures here.
 * - GST: 18% on (brokerage + exchangeTxn + sebi).
 * - SEBI: ₹10 per crore on total traded value (both sides). (IPFT ₹0.01/crore is folded in/ignored.)
 * - Stamp duty on BUY side only: intraday 0.003%, delivery 0.015%, futures 0.002%, options 0.003%.
 * - Exchange transaction charge both sides: equity 0.00307%, futures 0.00183%, options 0.03553% of premium.
 * - STT: delivery 0.1% both sides; intraday equity 0.025% on sell; futures 0.05% on sell;
 *   options 0.15% on sell premium (rate applicable from Apr-2026; may change).
 * - DP charge: ₹15.34 flat on delivery sell only (when sellValue > 0).
 *
 * Values are absolute traded values (₹). Negative inputs are treated as 0.
 */
object IndianCharges {

    data class Breakdown(
        val brokerage: Double,
        val stt: Double,
        val exchangeTxn: Double,
        val sebi: Double,
        val gst: Double,
        val stamp: Double,
        val dp: Double,
        val total: Double,
    )

    private fun brokerageCapped(buyValue: Double, sellValue: Double): Double =
        min(0.0003 * buyValue, 20.0) + min(0.0003 * sellValue, 20.0)

    private fun finish(
        buyValue: Double,
        sellValue: Double,
        brokerage: Double,
        stt: Double,
        exchangeTxn: Double,
        stamp: Double,
        dp: Double,
    ): Breakdown {
        val sebi = (buyValue + sellValue) * (10.0 / 1e7)
        val gst = 0.18 * (brokerage + exchangeTxn + sebi)
        val total = brokerage + stt + exchangeTxn + sebi + gst + stamp + dp
        return Breakdown(brokerage, stt, exchangeTxn, sebi, gst, stamp, dp, total)
    }

    fun equityIntraday(buyValue: Double, sellValue: Double): Breakdown {
        val buy = max(0.0, buyValue); val sell = max(0.0, sellValue)
        return finish(
            buyValue = buy, sellValue = sell,
            brokerage = brokerageCapped(buy, sell),
            stt = 0.00025 * sell,
            exchangeTxn = 0.0000307 * (buy + sell),
            stamp = 0.00003 * buy,
            dp = 0.0,
        )
    }

    fun equityDelivery(buyValue: Double, sellValue: Double): Breakdown {
        val buy = max(0.0, buyValue); val sell = max(0.0, sellValue)
        return finish(
            buyValue = buy, sellValue = sell,
            brokerage = 0.0,
            stt = 0.001 * (buy + sell),
            exchangeTxn = 0.0000307 * (buy + sell),
            stamp = 0.00015 * buy,
            dp = if (sell > 0) 15.34 else 0.0,
        )
    }

    fun futures(buyValue: Double, sellValue: Double): Breakdown {
        val buy = max(0.0, buyValue); val sell = max(0.0, sellValue)
        return finish(
            buyValue = buy, sellValue = sell,
            brokerage = brokerageCapped(buy, sell),
            stt = 0.0005 * sell,
            exchangeTxn = 0.0000183 * (buy + sell),
            stamp = 0.00002 * buy,
            dp = 0.0,
        )
    }

    fun options(buyPremiumValue: Double, sellPremiumValue: Double): Breakdown {
        val buy = max(0.0, buyPremiumValue); val sell = max(0.0, sellPremiumValue)
        return finish(
            buyValue = buy, sellValue = sell,
            brokerage = brokerageCapped(buy, sell),
            stt = 0.0015 * sell,
            exchangeTxn = 0.0003553 * (buy + sell),
            stamp = 0.00003 * buy,
            dp = 0.0,
        )
    }
}

/** Position-sizing / risk helpers. */
data class SizeResult(
    val qty: Int,
    val riskInr: Double,
    val capitalUsedInr: Double,
)

object RiskCalc {

    /**
     * qty = floor(riskInr / |entry-stop|) where riskInr = capital * riskPct.
     * qty 0 when stop == entry or risk <= 0. capitalUsed = qty * entry.
     */
    fun positionSize(capital: Double, riskPct: Double, entry: Double, stop: Double): SizeResult {
        val riskInr = max(0.0, capital * riskPct)
        val perUnit = abs(entry - stop)
        if (perUnit == 0.0 || riskInr <= 0.0 || entry <= 0.0) {
            return SizeResult(0, riskInr, 0.0)
        }
        val qty = floor(riskInr / perUnit).toInt().coerceAtLeast(0)
        return SizeResult(qty, riskInr, qty * entry)
    }

    /** Rupees at risk for one lot: pointsRisk * lotSize. */
    fun oneLotRiskInr(pointsRisk: Double, lotSize: Int): Double =
        max(0.0, pointsRisk) * lotSize

    /**
     * Kelly fraction f* = p - (1-p)/b, b = avgWin/|avgLoss|, clamped to 0..0.5.
     * [winRate] is a fraction 0..1. Returns 0 on invalid inputs.
     */
    fun kelly(winRate: Double, avgWin: Double, avgLoss: Double): Double {
        if (winRate !in 0.0..1.0 || avgWin <= 0.0 || avgLoss == 0.0) return 0.0
        val loss = abs(avgLoss)
        if (loss == 0.0) return 0.0
        val b = avgWin / loss
        if (b <= 0.0 || !b.isFinite()) return 0.0
        val f = winRate - (1.0 - winRate) / b
        if (!f.isFinite()) return 0.0
        return f.coerceIn(0.0, 0.5)
    }
}

/** Black-Scholes Greeks. Theta is per calendar day; vega is per 1% volatility point. */
data class Greeks(
    val delta: Double,
    val gamma: Double,
    val thetaPerDay: Double,
    val vegaPerPct: Double,
)

/**
 * Black-Scholes pricing with an Abramowitz-Stegun 7.1.26 erf approximation.
 * At/near expiry (years <= 0) or zero vol, price collapses to intrinsic value.
 */
object OptionsMath {

    private fun erf(x: Double): Double {
        val sign = if (x < 0) -1.0 else 1.0
        val ax = abs(x)
        val t = 1.0 / (1.0 + 0.3275911 * ax)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 +
            t * (-1.453152027 + t * 1.061405429))))
        val y = 1.0 - poly * exp(-ax * ax)
        return sign * y
    }

    private fun normCdf(x: Double): Double = 0.5 * (1.0 + erf(x / sqrt(2.0)))

    private fun normPdf(x: Double): Double = exp(-0.5 * x * x) / sqrt(2.0 * Math.PI)

    private fun d1(spot: Double, strike: Double, years: Double, rate: Double, vol: Double): Double {
        val volSqrtT = vol * sqrt(years)
        return (ln(spot / strike) + (rate + 0.5 * vol * vol) * years) / volSqrtT
    }

    fun price(spot: Double, strike: Double, years: Double, rate: Double, vol: Double, isCall: Boolean): Double {
        if (spot <= 0 || strike <= 0) return 0.0
        if (years <= 0 || vol <= 0) {
            val discK = strike * exp(-rate * max(0.0, years))
            return if (isCall) max(0.0, spot - discK) else max(0.0, discK - spot)
        }
        val dOne = d1(spot, strike, years, rate, vol)
        val dTwo = dOne - vol * sqrt(years)
        val discK = strike * exp(-rate * years)
        return if (isCall) {
            spot * normCdf(dOne) - discK * normCdf(dTwo)
        } else {
            discK * normCdf(-dTwo) - spot * normCdf(-dOne)
        }
    }

    fun greeks(spot: Double, strike: Double, years: Double, rate: Double, vol: Double, isCall: Boolean): Greeks {
        if (spot <= 0 || strike <= 0 || years <= 0 || vol <= 0) {
            val deltaStep = when {
                isCall && spot > strike -> 1.0
                !isCall && spot < strike -> -1.0
                else -> 0.0
            }
            return Greeks(deltaStep, 0.0, 0.0, 0.0)
        }
        val sqrtT = sqrt(years)
        val dOne = d1(spot, strike, years, rate, vol)
        val dTwo = dOne - vol * sqrtT
        val pdf = normPdf(dOne)
        val discK = strike * exp(-rate * years)
        val gamma = pdf / (spot * vol * sqrtT)
        val vegaPerPct = spot * pdf * sqrtT * 0.01
        return if (isCall) {
            val thetaAnnual = -(spot * pdf * vol) / (2.0 * sqrtT) - rate * discK * normCdf(dTwo)
            Greeks(normCdf(dOne), gamma, thetaAnnual / 365.0, vegaPerPct)
        } else {
            val thetaAnnual = -(spot * pdf * vol) / (2.0 * sqrtT) + rate * discK * normCdf(-dTwo)
            Greeks(normCdf(dOne) - 1.0, gamma, thetaAnnual / 365.0, vegaPerPct)
        }
    }

    /**
     * Implied volatility by bisection on vol in [0.001, 3.0], 100 iterations.
     * Returns 0.0 when years <= 0 or target price <= 0.
     */
    fun impliedVol(targetPrice: Double, spot: Double, strike: Double, years: Double, rate: Double, isCall: Boolean): Double {
        if (targetPrice <= 0 || years <= 0 || spot <= 0 || strike <= 0) return 0.0
        var lo = 0.001
        var hi = 3.0
        var mid = 0.5 * (lo + hi)
        repeat(100) {
            mid = 0.5 * (lo + hi)
            val p = price(spot, strike, years, rate, mid, isCall)
            if (p < targetPrice) lo = mid else hi = mid
        }
        return mid
    }

    /** Expected absolute move over [days]: spot * iv * sqrt(days/365). */
    fun expectedMove(spot: Double, ivAnnual: Double, days: Double): Double {
        if (spot <= 0 || ivAnnual <= 0 || days <= 0) return 0.0
        return spot * ivAnnual * sqrt(days / 365.0)
    }
}

/**
 * Money-weighted return (XIRR) over dated signed cash flows `(epochMillis, amount)`:
 * investments negative, returns positive. Year fraction = days / 365.0 and
 * XNPV(r) = sum(amount_i / (1 + r)^((t_i - t_0) / yearMillis)).
 * Solved by Newton-Raphson from 10% with a grid-bracketed bisection fallback,
 * at most 100 iterations each; the rate is constrained to (-0.9999, 10).
 * Returns null on empty input, non-finite amounts, single-sign flows (no sign
 * change) or when no root can be bracketed.
 */
object Xirr {

    private const val MS_PER_YEAR = 365.0 * 24.0 * 60.0 * 60.0 * 1000.0
    private const val MIN_RATE = -0.9999
    private const val MAX_RATE = 10.0
    private const val MAX_ITERS = 100

    private fun xnpv(rate: Double, sorted: List<Pair<Long, Double>>, t0: Long): Double {
        val base = 1.0 + rate
        if (base <= 0.0) return Double.NaN
        var sum = 0.0
        for ((t, amt) in sorted) {
            val years = (t - t0) / MS_PER_YEAR
            sum += amt / Math.pow(base, years)
        }
        return sum
    }

    private fun dxnpv(rate: Double, sorted: List<Pair<Long, Double>>, t0: Long): Double {
        val base = 1.0 + rate
        if (base <= 0.0) return Double.NaN
        var sum = 0.0
        for ((t, amt) in sorted) {
            val years = (t - t0) / MS_PER_YEAR
            if (years == 0.0) continue
            sum += -years * amt / Math.pow(base, years + 1.0)
        }
        return sum
    }

    private fun accept(r: Double): Double? =
        if (r.isFinite() && r > MIN_RATE && r < MAX_RATE) r else null

    fun xirr(flows: List<Pair<Long, Double>>): Double? {
        if (flows.size < 2) return null
        if (flows.any { !it.second.isFinite() }) return null
        if (flows.none { it.second > 0.0 } || flows.none { it.second < 0.0 }) return null
        val sorted = flows.sortedBy { it.first }
        val t0 = sorted.first().first

        fun f(r: Double): Double = xnpv(r, sorted, t0)

        // Newton-Raphson from 10%.
        var rate = 0.1
        for (i in 0 until MAX_ITERS) {
            val v = f(rate)
            if (!v.isFinite()) break
            if (abs(v) < 1e-7) return accept(rate)
            val d = dxnpv(rate, sorted, t0)
            if (!d.isFinite() || d == 0.0) break
            val next = rate - v / d
            if (!next.isFinite() || next <= MIN_RATE || next >= MAX_RATE) break
            if (abs(next - rate) < 1e-10) {
                val vn = f(next)
                if (vn.isFinite() && abs(vn) < 1e-4) return accept(next)
                break
            }
            rate = next
        }
        val vFinal = f(rate)
        if (vFinal.isFinite() && abs(vFinal) < 1e-6) return accept(rate)
        return bisect(sorted, t0)
    }

    private fun bisect(sorted: List<Pair<Long, Double>>, t0: Long): Double? {
        fun f(rate: Double): Double = xnpv(rate, sorted, t0)
        // Coarse grid over (-0.9999, 10) to find a sign-changing bracket.
        val grid = ArrayList<Double>()
        for (i in 0..80) grid.add(-0.9998 + 0.9998 * (i / 80.0))
        grid.add(0.001)
        for (i in 1..39) grid.add(i * 0.25)
        grid.add(MAX_RATE - 1e-6)
        var lo = Double.NaN
        var hi = Double.NaN
        var flo = 0.0
        for (i in 0 until grid.size - 1) {
            val a = grid[i]
            val b = grid[i + 1]
            val fa = f(a)
            val fb = f(b)
            if (!fa.isFinite() || !fb.isFinite()) continue
            if (abs(fa) < 1e-9) return accept(a)
            if (abs(fb) < 1e-9) return accept(b)
            if ((fa > 0.0 && fb < 0.0) || (fa < 0.0 && fb > 0.0)) {
                lo = a; hi = b; flo = fa
                break
            }
        }
        if (lo.isNaN() || hi.isNaN()) return null
        var l = lo
        var h = hi
        var fl = flo
        repeat(MAX_ITERS) {
            val mid = 0.5 * (l + h)
            val fm = f(mid)
            if (!fm.isFinite()) return null
            if (abs(fm) < 1e-7 || (h - l) < 1e-10) return accept(mid)
            if ((fl > 0.0 && fm > 0.0) || (fl < 0.0 && fm < 0.0)) {
                l = mid; fl = fm
            } else {
                h = mid
            }
        }
        return accept(0.5 * (l + h))
    }

    /**
     * Indian equity LTCG holding-period test: at least 365 days between buy and sell.
     * Approximates the statutory "12 months" rule with 365 calendar days; the exact
     * rule counts calendar months, which can differ by a day or two at month ends.
     */
    fun isLongTerm(buyTimeMillis: Long, sellTimeMillis: Long): Boolean {
        if (buyTimeMillis <= 0L || sellTimeMillis <= 0L) return false
        return sellTimeMillis - buyTimeMillis >= 365L * 24L * 60L * 60L * 1000L
    }
}

/** Top-level convenience alias for [Xirr.isLongTerm]. */
fun isLongTerm(buyTimeMillis: Long, sellTimeMillis: Long): Boolean =
    Xirr.isLongTerm(buyTimeMillis, sellTimeMillis)
