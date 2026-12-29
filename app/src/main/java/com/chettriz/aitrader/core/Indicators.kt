package com.chettriz.aitrader.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Indicator series + rule evaluation. Pure JVM (no Android imports) so it is unit-testable.
 *
 * Warm-up convention: a series entry is null until the indicator has enough data.
 * - SMA(p): first non-null at index p-1.
 * - EMA(p): seeded with the SMA of the first p values at index p-1, then k = 2/(p+1).
 * - RSI(p): Wilder smoothing; first non-null at index p. 100 if there are gains and
 *   no losses, 0 if there are losses and no gains, 50 if perfectly flat.
 * - MACD: EMA12 - EMA26 (the [period] argument is ignored); first non-null at index 25.
 * - CLOSE: every close, period ignored.
 */
object Indicators {

    fun closes(candles: List<Candle>): List<Double> = candles.map { it.close }

    /** SMA over [values]; null until index period-1. Period < 1 is treated as 1. */
    fun sma(values: List<Double>, period: Int): List<Double?> {
        val p = period.coerceAtLeast(1)
        if (values.size < p) return List(values.size) { null }
        val out = ArrayList<Double?>(values.size)
        var window = 0.0
        for (i in values.indices) {
            window += values[i]
            if (i >= p) window -= values[i - p]
            out.add(if (i >= p - 1) window / p else null)
        }
        return out
    }

    /** EMA over [values], seeded with SMA(p) at index p-1; null before that. */
    fun ema(values: List<Double>, period: Int): List<Double?> {
        val p = period.coerceAtLeast(1)
        val out = ArrayList<Double?>(values.size)
        repeat(values.size) { out.add(null) }
        if (values.size < p) return out
        val k = 2.0 / (p + 1)
        var seed = 0.0
        for (i in 0 until p) seed += values[i]
        seed /= p
        out[p - 1] = seed
        var prev = seed
        for (i in p until values.size) {
            prev = values[i] * k + prev * (1 - k)
            out[i] = prev
        }
        return out
    }

    /** Wilder RSI over [values]; null until index period. Flat series -> 50. */
    fun rsi(values: List<Double>, period: Int): List<Double?> {
        val p = period.coerceAtLeast(1)
        val out = ArrayList<Double?>(values.size)
        repeat(values.size) { out.add(null) }
        if (values.size <= p) return out
        fun rsiFrom(avgGain: Double, avgLoss: Double): Double = when {
            avgGain == 0.0 && avgLoss == 0.0 -> 50.0
            avgLoss == 0.0 -> 100.0
            else -> 100 - 100 / (1 + avgGain / avgLoss)
        }
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..p) {
            val d = values[i] - values[i - 1]
            if (d > 0) avgGain += d else avgLoss += -d
        }
        avgGain /= p
        avgLoss /= p
        out[p] = rsiFrom(avgGain, avgLoss)
        for (i in p + 1 until values.size) {
            val d = values[i] - values[i - 1]
            val gain = if (d > 0) d else 0.0
            val loss = if (d < 0) -d else 0.0
            avgGain = (avgGain * (p - 1) + gain) / p
            avgLoss = (avgLoss * (p - 1) + loss) / p
            out[i] = rsiFrom(avgGain, avgLoss)
        }
        return out
    }

    /** MACD line (EMA12 - EMA26) over [values]; null until index 25. */
    fun macd(values: List<Double>): List<Double?> {
        val fast = ema(values, 12)
        val slow = ema(values, 26)
        return List(values.size) { i ->
            val f = fast[i]
            val s = slow[i]
            if (f == null || s == null) null else f - s
        }
    }

    /** The series for [kind]/[period] over [candles]; same length as [candles]. */
    fun series(candles: List<Candle>, kind: SeriesKind, period: Int): List<Double?> {
        if (candles.isEmpty()) return emptyList()
        val closes = closes(candles)
        return when (kind) {
            SeriesKind.CLOSE -> closes
            SeriesKind.SMA -> sma(closes, period.coerceAtLeast(1))
            SeriesKind.EMA -> ema(closes, period.coerceAtLeast(1))
            SeriesKind.RSI -> rsi(closes, if (period <= 0) 14 else period)
            SeriesKind.MACD -> macd(closes)
        }
    }

    /**
     * Compares left vs right at one index. Crosses need the previous index:
     * CROSSES_ABOVE means left was <= right previously and is now strictly above.
     * Any null input -> false.
     */
    fun compare(left: Double?, prevLeft: Double?, right: Double?, prevRight: Double?, op: Op): Boolean {
        if (left == null || right == null) return false
        // Crosses use a tiny relative epsilon so floating-point drift on a perfectly
        // flat series (EMA9 vs EMA21 both exactly at the flat price, up to rounding)
        // does not register as a phantom cross.
        val eps = 1e-9 * maxOf(1.0, kotlin.math.abs(left), kotlin.math.abs(right))
        return when (op) {
            Op.GT -> left > right
            Op.LT -> left < right
            Op.GTE -> left >= right
            Op.LTE -> left <= right
            Op.CROSSES_ABOVE -> prevLeft != null && prevRight != null &&
                left > right + eps && prevLeft <= prevRight + eps
            Op.CROSSES_BELOW -> prevLeft != null && prevRight != null &&
                left < right - eps && prevLeft >= prevRight - eps
        }
    }

    /**
     * Evaluates [rule] at [index] in [candles]. Null series values make that condition
     * false. An empty condition list is false. Crosses use index-1 as "previous".
     */
    fun evaluate(rule: Rule, candles: List<Candle>, index: Int): Boolean {
        if (rule.conditions.isEmpty() || index !in candles.indices) return false
        // Small per-call cache so repeated kinds/periods are computed once.
        val cache = HashMap<Pair<SeriesKind, Int>, List<Double?>>()
        fun ser(kind: SeriesKind, period: Int): List<Double?> =
            cache.getOrPut(kind to period) { series(candles, kind, period) }

        fun conditionTrue(c: Condition): Boolean {
            val left = ser(c.leftKind, c.leftPeriod)
            val lNow = left.getOrNull(index)
            val lPrev = left.getOrNull(index - 1)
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
            return compare(lNow, lPrev, rNow, rPrev, c.op)
        }

        return when (rule.combine) {
            Combine.AND -> rule.conditions.all { conditionTrue(it) }
            Combine.OR -> rule.conditions.any { conditionTrue(it) }
        }
    }

    /**
     * The mirror-image rule: every operator flipped (GT<->LT, GTE<->LTE,
     * CROSSES_ABOVE<->CROSSES_BELOW), sides unchanged. Used as the "opposite signal"
     * for exits/short entries in LONG_SHORT mode (e.g. EMA9 crosses above EMA20
     * mirrors to EMA9 crosses below EMA20; "close > 24000" mirrors to "close < 24000").
     */
    fun mirrored(rule: Rule): Rule = Rule(
        combine = rule.combine,
        conditions = rule.conditions.map { c ->
            c.copy(
                op = when (c.op) {
                    Op.GT -> Op.LT
                    Op.LT -> Op.GT
                    Op.GTE -> Op.LTE
                    Op.LTE -> Op.GTE
                    Op.CROSSES_ABOVE -> Op.CROSSES_BELOW
                    Op.CROSSES_BELOW -> Op.CROSSES_ABOVE
                },
            )
        },
    )

    // ---- Advanced series (Phase 1). List<Double> with Double.NaN during warm-up,
    // same length as candles. Wilder smoothing where noted. ----

    private fun trueRanges(candles: List<Candle>): DoubleArray {
        val tr = DoubleArray(candles.size)
        for (i in candles.indices) {
            val c = candles[i]
            tr[i] = if (i == 0) c.high - c.low else max(
                c.high - c.low,
                max(abs(c.high - candles[i - 1].close), abs(c.low - candles[i - 1].close)),
            )
        }
        return tr
    }

    /** Wilder-smoothed ATR; NaN until index period-1. */
    fun atr(candles: List<Candle>, period: Int = 14): List<Double> {
        if (candles.isEmpty()) return emptyList()
        val p = period.coerceAtLeast(1)
        val out = DoubleArray(candles.size) { Double.NaN }
        if (candles.size < p) return out.toList()
        val tr = trueRanges(candles)
        var value = 0.0
        for (i in 0 until p) value += tr[i]
        value /= p
        out[p - 1] = value
        for (i in p until candles.size) {
            value = (value * (p - 1) + tr[i]) / p
            out[i] = value
        }
        return out.toList()
    }

    /** Wilder ADX. DI non-NaN from index period; ADX non-NaN from index 2*period-1. */
    fun adx(candles: List<Candle>, period: Int = 14): AdxResult {
        val n = candles.size
        val plusDi = DoubleArray(n) { Double.NaN }
        val minusDi = DoubleArray(n) { Double.NaN }
        val adxLine = DoubleArray(n) { Double.NaN }
        if (n <= period) return AdxResult(plusDi.toList(), minusDi.toList(), adxLine.toList())
        val p = period.coerceAtLeast(1)
        val tr = trueRanges(candles)
        val plusDm = DoubleArray(n)
        val minusDm = DoubleArray(n)
        for (i in 1 until n) {
            val up = candles[i].high - candles[i - 1].high
            val down = candles[i - 1].low - candles[i].low
            plusDm[i] = if (up > down && up > 0) up else 0.0
            minusDm[i] = if (down > up && down > 0) down else 0.0
        }
        var sTr = 0.0; var sPlus = 0.0; var sMinus = 0.0
        for (i in 1..p) { sTr += tr[i]; sPlus += plusDm[i]; sMinus += minusDm[i] }
        val dx = DoubleArray(n) { Double.NaN }
        fun diAt(i: Int) {
            val pd = if (sTr == 0.0) 0.0 else 100.0 * sPlus / sTr
            val md = if (sTr == 0.0) 0.0 else 100.0 * sMinus / sTr
            plusDi[i] = pd; minusDi[i] = md
            val sum = pd + md
            dx[i] = if (sum == 0.0) 0.0 else 100.0 * abs(pd - md) / sum
        }
        diAt(p)
        for (i in p + 1 until n) {
            sTr = sTr - sTr / p + tr[i]
            sPlus = sPlus - sPlus / p + plusDm[i]
            sMinus = sMinus - sMinus / p + minusDm[i]
            diAt(i)
        }
        val seedEnd = 2 * p - 1
        if (n > seedEnd) {
            var adxVal = 0.0
            for (i in p..seedEnd) adxVal += dx[i]
            adxVal /= p
            adxLine[seedEnd] = adxVal
            for (i in seedEnd + 1 until n) {
                adxVal = (adxVal * (p - 1) + dx[i]) / p
                adxLine[i] = adxVal
            }
        }
        return AdxResult(plusDi.toList(), minusDi.toList(), adxLine.toList())
    }

    /** Supertrend final-band line; NaN until ATR warm-up. Locked (non-repainting) per bar. */
    fun supertrend(candles: List<Candle>, period: Int = 10, mult: Double = 3.0): List<Double> {
        val n = candles.size
        val out = DoubleArray(n) { Double.NaN }
        if (n == 0) return emptyList()
        val atrLine = atr(candles, period)
        var finalUpper = Double.NaN
        var finalLower = Double.NaN
        var uptrend = true
        for (i in 0 until n) {
            val a = atrLine[i]
            if (a.isNaN()) continue
            val hl2 = (candles[i].high + candles[i].low) / 2.0
            val basicUpper = hl2 + mult * a
            val basicLower = hl2 - mult * a
            if (finalUpper.isNaN() || finalLower.isNaN()) {
                finalUpper = basicUpper; finalLower = basicLower
            } else {
                finalUpper = if (basicUpper < finalUpper || candles[i - 1].close > finalUpper) basicUpper else finalUpper
                finalLower = if (basicLower > finalLower || candles[i - 1].close < finalLower) basicLower else finalLower
            }
            if (uptrend) {
                var st = finalLower
                if (candles[i].close < st) { uptrend = false; st = finalUpper }
                out[i] = st
            } else {
                var st = finalUpper
                if (candles[i].close > st) { uptrend = true; st = finalLower }
                out[i] = st
            }
        }
        return out.toList()
    }

    /** Bollinger Bands (population SD). percentB = 0.5 when band width is zero; widthPct 0 if mid 0. */
    fun bollinger(candles: List<Candle>, period: Int = 20, mult: Double = 2.0): BollingerResult {
        val n = candles.size
        val mid = DoubleArray(n) { Double.NaN }
        val upper = DoubleArray(n) { Double.NaN }
        val lower = DoubleArray(n) { Double.NaN }
        val pctB = DoubleArray(n) { Double.NaN }
        val width = DoubleArray(n) { Double.NaN }
        if (n == 0) return BollingerResult(mid.toList(), upper.toList(), lower.toList(), pctB.toList(), width.toList())
        val p = period.coerceAtLeast(1)
        val smaLine = sma(closes(candles), p)
        for (i in 0 until n) {
            val m = smaLine[i] ?: continue
            var variance = 0.0
            for (j in i - p + 1..i) {
                val d = candles[j].close - m
                variance += d * d
            }
            val sd = sqrt(variance / p)
            val up = m + mult * sd
            val lo = m - mult * sd
            mid[i] = m; upper[i] = up; lower[i] = lo
            pctB[i] = if (up == lo) 0.5 else (candles[i].close - lo) / (up - lo)
            width[i] = if (m == 0.0) 0.0 else (up - lo) / m * 100.0
        }
        return BollingerResult(mid.toList(), upper.toList(), lower.toList(), pctB.toList(), width.toList())
    }

    /** Session VWAP on typical price (H+L+C)/3, resetting when UTC day bucket changes. */
    fun vwap(candles: List<Candle>): List<Double> {
        val out = DoubleArray(candles.size)
        var cumPv = 0.0
        var cumVol = 0.0
        var dayBucket = Long.MIN_VALUE
        for (i in candles.indices) {
            val c = candles[i]
            val bucket = c.time / 86_400_000L
            if (bucket != dayBucket) {
                dayBucket = bucket
                cumPv = 0.0; cumVol = 0.0
            }
            val typical = (c.high + c.low + c.close) / 3.0
            cumPv += typical * c.volume
            cumVol += c.volume
            out[i] = if (cumVol == 0.0) typical else cumPv / cumVol
        }
        return out.toList()
    }

    /** Stochastic %K/%D. %K = 50 on flat range; %D is SMA(dPeriod) of %K. */
    fun stochastic(candles: List<Candle>, kPeriod: Int = 14, dPeriod: Int = 3): StochResult {
        val n = candles.size
        val k = DoubleArray(n) { Double.NaN }
        val d = DoubleArray(n) { Double.NaN }
        if (n == 0) return StochResult(k.toList(), d.toList())
        val kp = kPeriod.coerceAtLeast(1)
        val dp = dPeriod.coerceAtLeast(1)
        for (i in kp - 1 until n) {
            var hh = candles[i - kp + 1].high
            var ll = candles[i - kp + 1].low
            for (j in i - kp + 1..i) {
                if (candles[j].high > hh) hh = candles[j].high
                if (candles[j].low < ll) ll = candles[j].low
            }
            k[i] = if (hh == ll) 50.0 else 100.0 * (candles[i].close - ll) / (hh - ll)
        }
        for (i in kp - 1 + dp - 1 until n) {
            var sum = 0.0
            for (j in i - dp + 1..i) sum += k[j]
            d[i] = sum / dp
        }
        return StochResult(k.toList(), d.toList())
    }

    /** On-Balance Volume; starts at 0, adds/subtracts volume on up/down closes. */
    fun obv(candles: List<Candle>): List<Double> {
        val out = DoubleArray(candles.size)
        var value = 0.0
        for (i in candles.indices) {
            if (i > 0) {
                value += when {
                    candles[i].close > candles[i - 1].close -> candles[i].volume.toDouble()
                    candles[i].close < candles[i - 1].close -> -candles[i].volume.toDouble()
                    else -> 0.0
                }
            }
            out[i] = value
        }
        return out.toList()
    }

    /** Rate of change in percent vs [period] bars ago; NaN until index period. */
    fun roc(candles: List<Candle>, period: Int = 10): List<Double> {
        val out = DoubleArray(candles.size) { Double.NaN }
        val p = period.coerceAtLeast(1)
        for (i in p until candles.size) {
            val prev = candles[i - p].close
            out[i] = if (prev == 0.0) 0.0 else (candles[i].close - prev) / prev * 100.0
        }
        return out.toList()
    }
}

/** Wilder DI/ADX series (NaN during warm-up). */
data class AdxResult(
    val plusDi: List<Double>,
    val minusDi: List<Double>,
    val adx: List<Double>,
)

/** Bollinger band series (NaN during warm-up). */
data class BollingerResult(
    val mid: List<Double>,
    val upper: List<Double>,
    val lower: List<Double>,
    val percentB: List<Double>,
    val widthPct: List<Double>,
)

/** Stochastic oscillator series (NaN during warm-up). */
data class StochResult(
    val percentK: List<Double>,
    val percentD: List<Double>,
)
