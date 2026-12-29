package com.chettriz.aitrader.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Random
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Market data sources.
 *
 * [SyntheticMarket] is deterministic (seeded from the symbol) so backtests and the
 * paper ticker behave identically across runs on the same symbol/interval. It is a
 * stand-in, not real data — callers should label it as such in the UI.
 * [YahooFetcher] tries the real Yahoo chart API and throws on any failure; the
 * caller is expected to fall back to [SyntheticMarket] and label the data.
 * Candle times are epoch milliseconds from both sources.
 */
object SyntheticMarket {

    data class SymbolInfo(
        val symbol: String,
        val yahoo: String,
        val basePrice: Double,
        val label: String,
    )

    // FINNIFTY uses Yahoo's real ^CNXFIN ticker (the ^NSEFINT alias in the brief does
    // not resolve on Yahoo); MIDCPNIFTY falls back to synthetic if Yahoo rejects it.
    val symbols: List<SymbolInfo> = listOf(
        SymbolInfo("NIFTY", "^NSEI", 24350.0, "Nifty 50"),
        SymbolInfo("BANKNIFTY", "^NSEBANK", 51200.0, "Nifty Bank"),
        SymbolInfo("FINNIFTY", "^CNXFIN", 24000.0, "Nifty Financial Services"),
        SymbolInfo("MIDCPNIFTY", "^NSEMDCP", 12800.0, "Nifty Midcap"),
        SymbolInfo("RELIANCE", "RELIANCE.NS", 2950.0, "Reliance Industries"),
        SymbolInfo("TCS", "TCS.NS", 3850.0, "Tata Consultancy"),
        SymbolInfo("HDFCBANK", "HDFCBANK.NS", 1750.0, "HDFC Bank"),
        SymbolInfo("INFY", "INFY.NS", 1600.0, "Infosys"),
        SymbolInfo("SBIN", "SBIN.NS", 820.0, "State Bank of India"),
        SymbolInfo("BTCUSD", "BTC-USD", 98000.0, "Bitcoin / USD"),
    )

    fun info(symbol: String): SymbolInfo {
        val key = symbol.uppercase().trim()
        return symbols.firstOrNull { it.symbol == key }
            ?: Universe.find(key)
            ?: Universe.genericInfo(key)
    }

    fun basePrice(symbol: String): Double = info(symbol).basePrice

    private fun round2(x: Double): Double = Math.round(x * 100.0) / 100.0

    /**
     * Deterministic random-walk candles: seeded from `symbol.hashCode()` plus the
     * interval, with a slow sine drift and alternating trend regimes every ~40 bars
     * so EMA/RSI/MACD and the backtester produce realistic signal activity.
     * Identical arguments always yield identical candles.
     */
    fun candles(symbol: String, count: Int = 220, intervalMinutes: Int = 5): List<Candle> {
        val info = info(symbol)
        val n = count.coerceAtLeast(1)
        val seed = (info.symbol.hashCode().toLong() shl 16) xor (intervalMinutes.toLong() * 2654435761L)
        val rng = Random(seed)
        val stepMs = intervalMinutes.coerceAtLeast(1).toLong() * 60_000L
        val now = System.currentTimeMillis()
        val end = now - (now % stepMs)
        val startTime = end - stepMs * n

        var price = info.basePrice * 0.985
        val out = ArrayList<Candle>(n)
        for (i in 0 until n) {
            val regime = (i / 40) % 3 // 0 up, 1 down, 2 flat-ish
            val regimeDrift = when (regime) {
                0 -> 0.0011
                1 -> -0.0009
                else -> 0.0001
            }
            val drift = regimeDrift + 0.0005 * sin(i / 18.0)
            val open = price
            val close = open * (1 + drift + rng.nextGaussian() * 0.0018)
            val high = max(open, close) * (1 + abs(rng.nextGaussian() * 0.0007))
            val low = min(open, close) * (1 - abs(rng.nextGaussian() * 0.0007))
            val volume = (5_000 + rng.nextDouble() * 45_000).toLong()
            out.add(
                Candle(
                    time = startTime + i * stepMs,
                    open = round2(open),
                    high = round2(high),
                    low = round2(low),
                    close = round2(close),
                    volume = volume,
                ),
            )
            price = close
        }
        return out
    }

    private val tickRandom = Random()

    /** One small random-walk step of roughly 0.05% (clamped to +/-0.15%). Not seeded. */
    fun nextPrice(symbol: String, current: Double): Double {
        val step = (tickRandom.nextGaussian() * 0.0005).coerceIn(-0.0015, 0.0015)
        return round2(current * (1 + step))
    }

    /** Folds a tick [price] at [time] into [prev], keeping its open and widening high/low. */
    fun candleFromTick(prev: Candle, price: Double, time: Long): Candle = Candle(
        time = time,
        open = prev.open,
        high = max(prev.high, price),
        low = min(prev.low, price),
        close = price,
        volume = prev.volume,
    )
}

/**
 * Yahoo Finance chart API fetcher (OkHttp). Throws [IOException] /
 * [IllegalStateException] on any failure — the caller falls back to synthetic data
 * and must label it. Never call from the main thread (runs on Dispatchers.IO anyway).
 *
 * Timeframe mapping: 1m->1m/1d, 5m->5m/5d, 15m->15m/5d, 30m->30m/5d,
 * 60m/1h->60m/1mo, 1d->1d/2y, anything else -> 5m/5d. (15m/1mo would return
 * ~2500 bars; 5d keeps responses modest while still giving 300+ bars. Daily uses
 * 2y for ~500 bars, giving the daily backtest and scanner enough history.)
 */
object YahooFetcher {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    fun intervalAndRange(timeframe: String): Pair<String, String> = when (timeframe.lowercase()) {
        "1m" -> "1m" to "1d"
        "15m" -> "15m" to "5d"
        "30m" -> "30m" to "5d"
        "60m", "1h" -> "60m" to "1mo"
        "1d" -> "1d" to "2y"
        else -> "5m" to "5d"
    }

    suspend fun fetch(symbol: String, timeframe: String): List<Candle> = withContext(Dispatchers.IO) {
        val info = SyntheticMarket.info(symbol)
        val (interval, range) = intervalAndRange(timeframe)
        val encoded = URLEncoder.encode(info.yahoo, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded" +
            "?interval=$interval&range=$range&includePrePost=false"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android) ChettrizAiTrader/1.0")
            .header("Accept", "application/json")
            .get()
            .build()
        val body = client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Yahoo HTTP ${resp.code} for ${info.symbol}")
            }
            text
        }
        parseChart(body)
    }

    /** Parses a Yahoo chart response body. Throws if the shape is unusable. */
    fun parseChart(body: String): List<Candle> {
        val root = JSONObject(body)
        val chart = root.optJSONObject("chart") ?: throw IOException("Yahoo response missing 'chart'")
        val result = chart.optJSONArray("result")?.optJSONObject(0)
            ?: throw IOException("Yahoo response has no result")
        val timestamps = result.optJSONArray("timestamp")
            ?: throw IOException("Yahoo response has no timestamps")
        val quote = result.optJSONObject("indicators")
            ?.optJSONArray("quote")?.optJSONObject(0)
            ?: throw IOException("Yahoo response has no quote series")
        val opens = quote.optJSONArray("open")
        val highs = quote.optJSONArray("high")
        val lows = quote.optJSONArray("low")
        val closes = quote.optJSONArray("close")
        val volumes = quote.optJSONArray("volume")
        if (opens == null || highs == null || lows == null || closes == null) {
            throw IOException("Yahoo response missing OHLC arrays")
        }
        val out = ArrayList<Candle>()
        for (i in 0 until timestamps.length()) {
            if (i >= opens.length() || i >= highs.length() || i >= lows.length() || i >= closes.length()) break
            if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
            val volume = if (volumes != null && i < volumes.length() && !volumes.isNull(i)) {
                volumes.optLong(i, 0)
            } else {
                0L
            }
            out.add(
                Candle(
                    time = timestamps.optLong(i, 0) * 1000L,
                    open = opens.optDouble(i),
                    high = highs.optDouble(i),
                    low = lows.optDouble(i),
                    close = closes.optDouble(i),
                    volume = volume,
                ),
            )
        }
        if (out.isEmpty()) throw IOException("Yahoo returned no usable candles")
        return out
    }
}
