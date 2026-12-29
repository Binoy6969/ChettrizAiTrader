package com.chettriz.aitrader.core

import java.util.Locale

/**
 * Preset scanners over daily candles. Pure JVM and deterministic: the same
 * `data` map always yields the same hits. Every series is computed in one pass
 * per symbol and all conditions are NaN-guarded; symbols with fewer than
 * [Scanner.MIN_CANDLES] candles (or non-finite prices) are skipped.
 */
enum class ScanPreset(val label: String) {
    MOMENTUM("Momentum"),
    OVERSOLD_BOUNCE("Oversold bounce"),
    BREAKOUT_20("20-bar breakout"),
    TREND_STRENGTH("Trend strength"),
}

/** One scanner match. [detail] is plain human-readable text (no currency formatting). */
data class ScanHit(
    val symbol: String,
    val label: String,
    val price: Double,
    val changePct: Double,
    val detail: String,
)

object Scanner {

    const val MIN_CANDLES = 60

    fun scan(
        preset: ScanPreset,
        data: Map<String, List<Candle>>,
        labels: (String) -> String,
    ): List<ScanHit> {
        val hits = ArrayList<ScanHit>()
        for ((symbol, candles) in data) {
            if (candles.size < MIN_CANDLES) continue
            val closes = Indicators.closes(candles)
            if (closes.any { !it.isFinite() }) continue
            val last = candles.last()
            val price = last.close
            if (!price.isFinite() || price <= 0.0) continue

            val changeRaw = HeatCalc.changePct(candles, "1d")
            val changePct = if (changeRaw.isFinite()) changeRaw else 0.0
            val rawDetail = when (preset) {
                ScanPreset.MOMENTUM -> momentumDetail(closes)
                ScanPreset.OVERSOLD_BOUNCE -> oversoldDetail(closes)
                ScanPreset.BREAKOUT_20 -> breakoutDetail(candles)
                ScanPreset.TREND_STRENGTH -> trendDetail(candles)
            } ?: continue
            hits.add(
                ScanHit(
                    symbol = symbol,
                    label = labels(symbol),
                    price = price,
                    changePct = changePct,
                    detail = rawDetail,
                ),
            )
        }
        return hits.sortedByDescending { it.changePct }
    }

    private fun momentumDetail(closes: List<Double>): String? {
        val last = closes.last()
        val ema20 = Indicators.ema(closes, 20).getOrNull(closes.lastIndex) ?: return null
        if (!ema20.isFinite() || last <= ema20) return null
        val rsi = Indicators.rsi(closes, 14)
        val rNow = rsi.getOrNull(closes.lastIndex) ?: return null
        val rPrev = rsi.getOrNull(closes.lastIndex - 3) ?: return null
        if (!rNow.isFinite() || !rPrev.isFinite()) return null
        if (rNow < 50.0 || rNow > 70.0 || rNow <= rPrev) return null
        val macdLine = Indicators.macd(closes)
        val macdLast = macdLine.getOrNull(closes.lastIndex) ?: return null
        val macdValues = macdLine.mapNotNull { it }
        val signalLast = Indicators.ema(macdValues, 9).lastOrNull() ?: return null
        if (!macdLast.isFinite() || signalLast == null || !signalLast.isFinite()) return null
        if (macdLast <= signalLast) return null
        return String.format(Locale.US, "RSI %.1f · EMA20 ↑ · MACD > signal", rNow)
    }

    private fun oversoldDetail(closes: List<Double>): String? {
        val rsi = Indicators.rsi(closes, 14)
        val rNow = rsi.getOrNull(closes.lastIndex) ?: return null
        val rPrev = rsi.getOrNull(closes.lastIndex - 3) ?: return null
        if (!rNow.isFinite() || !rPrev.isFinite()) return null
        if (rNow >= 35.0 || rNow <= rPrev) return null
        return String.format(Locale.US, "RSI %.1f rising from oversold", rNow)
    }

    private fun breakoutDetail(candles: List<Candle>): String? {
        val last = candles.last()
        val price = last.close
        if (!price.isFinite()) return null
        // Prior 20 bars excludes the last candle.
        val prior = candles.subList(candles.size - 21, candles.size - 1)
        if (prior.any { !it.high.isFinite() || it.high <= 0.0 }) return null
        val priorHigh = prior.maxOf { it.high }
        if (price <= priorHigh) return null
        val avgVol = prior.sumOf { it.volume.coerceAtLeast(0L) }.toDouble() / prior.size
        val lastVol = last.volume.coerceAtLeast(0L).toDouble()
        // All-zero volume series (e.g. some indices/synthetic sources) passes on price alone.
        val volOk = if (avgVol <= 0.0) true else lastVol >= 1.2 * avgVol
        if (!volOk) return null
        val volMult = if (avgVol > 0.0) lastVol / avgVol else 0.0
        return String.format(Locale.US, "Close %.2f > 20-bar high %.2f · Vol x%.1f", price, priorHigh, volMult)
    }

    private fun trendDetail(candles: List<Candle>): String? {
        val closes = Indicators.closes(candles)
        val ema20 = Indicators.ema(closes, 20).getOrNull(closes.lastIndex) ?: return null
        val ema50 = Indicators.ema(closes, 50).getOrNull(closes.lastIndex) ?: return null
        if (!ema20.isFinite() || !ema50.isFinite() || ema20 <= ema50) return null
        val adxRes = Indicators.adx(candles, 14)
        val adx = adxRes.adx.getOrNull(candles.lastIndex) ?: return null
        val plus = adxRes.plusDi.getOrNull(candles.lastIndex) ?: return null
        val minus = adxRes.minusDi.getOrNull(candles.lastIndex) ?: return null
        if (!adx.isFinite() || !plus.isFinite() || !minus.isFinite()) return null
        if (adx < 25.0 || plus <= minus) return null
        return String.format(Locale.US, "ADX %.1f · +DI %.1f > -DI %.1f", adx, plus, minus)
    }
}
