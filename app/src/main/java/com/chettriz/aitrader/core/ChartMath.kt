package com.chettriz.aitrader.core

/**
 * Pure, JVM-testable helpers behind the Compose candlestick chart.
 * No Android or Compose APIs so they can be covered by plain unit tests.
 */
object ChartMath {

    /** Closed price envelope of one chart window. */
    data class PriceBounds(val low: Double, val high: Double) {
        val span: Double get() = high - low
    }

    /** A doji (close == open) counts as bullish, matching the chart's candle colouring. */
    fun isBullish(c: Candle): Boolean = c.close >= c.open

    fun isBearish(c: Candle): Boolean = c.close < c.open

    /** Total traded volume across [candles] (0 for an empty list). */
    fun volumeSum(candles: List<Candle>): Long = candles.sumOf { it.volume }

    /** Largest single-bar volume, or 0 when there are no candles. */
    fun maxVolume(candles: List<Candle>): Long = candles.maxOfOrNull { it.volume } ?: 0L

    /** Raw [low, high] envelope of the wicks, or null for an empty list. */
    fun priceBounds(candles: List<Candle>): PriceBounds? {
        if (candles.isEmpty()) return null
        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE
        for (c in candles) {
            if (c.low < lo) lo = c.low
            if (c.high > hi) hi = c.high
        }
        return PriceBounds(lo, hi)
    }

    /**
     * Price bounds padded by [padFraction] of the span so candles never touch the
     * chart edges. A flat or degenerate series gets a small non-zero span.
     */
    fun paddedBounds(candles: List<Candle>, padFraction: Double = 0.08): PriceBounds? {
        val raw = priceBounds(candles) ?: return null
        val pad = padFraction.coerceAtLeast(0.0)
        val flat = !raw.span.isFinite() || raw.span < 0.01
        return if (flat) {
            val mid = (raw.low + raw.high) / 2.0
            val safeSpan = maxOf(0.01, kotlin.math.abs(raw.high) * 0.01)
            val p = safeSpan * pad + safeSpan * 0.5
            PriceBounds(mid - p, mid + p)
        } else {
            val p = raw.span * pad
            PriceBounds(raw.low - p, raw.high + p)
        }
    }
}
