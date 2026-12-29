package com.chettriz.aitrader.core

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

/** Selectable free/paid market-data websites. Yahoo needs no key; Alpha Vantage needs a free key. */
enum class DataSource(val label: String, val needsKey: Boolean) {
    YAHOO("Yahoo Finance (free)", false),
    STOOQ("Stooq (free, daily)", false),
    ALPHA_VANTAGE("Alpha Vantage (free key)", true),
    SYNTHETIC("Simulated (offline)", false),
}

data class FetchResult(val candles: List<Candle>, val label: String)

/**
 * Single entry point used by the ViewModel/chart/backtest so the user can switch
 * data websites from the Market tab. Every source falls back to the deterministic
 * synthetic series with an honest "Simulated" label - never fake-live data.
 */
object MarketDataFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(source: DataSource, symbol: String, timeframe: String, alphaKey: String = ""): FetchResult {
        return try {
            when (source) {
                DataSource.YAHOO -> {
                    val cs = YahooFetcher.fetch(symbol, timeframe)
                    if (cs.size < 5) throw IOException("Yahoo returned too few candles")
                    FetchResult(cs, "Live · Yahoo Finance (delayed)")
                }
                DataSource.STOOQ -> {
                    val cs = fetchStooq(symbol)
                    if (cs.size < 5) throw IOException("Stooq returned too few candles")
                    FetchResult(cs.takeLast(300), "Live · Stooq (daily, delayed)")
                }
                DataSource.ALPHA_VANTAGE -> {
                    if (alphaKey.isBlank()) throw IOException("Alpha Vantage API key missing - add it in AI Settings (More tab)")
                    val cs = fetchAlphaVantage(symbol, timeframe, alphaKey)
                    if (cs.size < 5) throw IOException("Alpha Vantage returned too few candles")
                    FetchResult(cs, "Live · Alpha Vantage (delayed)")
                }
                DataSource.SYNTHETIC -> synthetic(symbol, timeframe)
            }
        } catch (e: Exception) {
            val s = synthetic(symbol, timeframe)
            s.copy(label = "Simulated · " + (e.message ?: "source unavailable").take(80))
        }
    }

    fun synthetic(symbol: String, timeframe: String): FetchResult {
        val minutes = HeatCalc.tfMinutes(timeframe)
        val cs = SyntheticMarket.candles(symbol, 220, minutes)
        return FetchResult(cs, "Simulated (offline demo data)")
    }

    /** Stooq free daily CSV: https://stooq.com/q/d/l/?s=reliance.in&i=d */
    private fun fetchStooq(symbol: String): List<Candle> {
        val info = SyntheticMarket.info(symbol)
        val stooqSym = when (info.symbol) {
            "NIFTY" -> "^nifty"
            "BANKNIFTY" -> "^banknifty"
            "BTCUSD" -> "btcusd"
            else -> info.yahoo.substringBefore(".").lowercase(Locale.US) + ".in"
        }
        val url = "https://stooq.com/q/d/l/?s=" + URLEncoder.encode(stooqSym, "UTF-8") + "&i=d"
        val req = Request.Builder().url(url).header("User-Agent", "ChettrizAiTrader/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Stooq HTTP ${resp.code}")
            val body = resp.body?.string() ?: throw IOException("Stooq empty body")
            return parseStooqCsv(body)
        }
    }

    /** Parse Stooq daily CSV (Date,Open,High,Low,Close,Volume). Pure - JVM testable. */
    fun parseStooqCsv(body: String): List<Candle> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val out = ArrayList<Candle>()
        val lines = body.lines()
        for (i in 1 until lines.size) {
            val p = lines[i].split(",")
            if (p.size < 6) continue
            val o = p[1].toDoubleOrNull() ?: continue
            val h = p[2].toDoubleOrNull() ?: continue
            val l = p[3].toDoubleOrNull() ?: continue
            val c = p[4].toDoubleOrNull() ?: continue
            val v = p[5].toDoubleOrNull()?.toLong() ?: 0L
            val t = runCatching { fmt.parse(p[0])?.time ?: 0L }.getOrDefault(0L)
            out.add(Candle(t, o, h, l, c, v))
        }
        return out
    }

    private fun fetchAlphaVantage(symbol: String, timeframe: String, apiKey: String): List<Candle> {
        val info = SyntheticMarket.info(symbol)
        val (fn, interval) = when (timeframe.lowercase()) {
            "1m" -> "TIME_SERIES_INTRADAY" to "1min"
            "5m" -> "TIME_SERIES_INTRADAY" to "5min"
            "15m" -> "TIME_SERIES_INTRADAY" to "15min"
            "30m" -> "TIME_SERIES_INTRADAY" to "30min"
            "60m", "1h" -> "TIME_SERIES_INTRADAY" to "60min"
            else -> "TIME_SERIES_DAILY" to ""
        }
        val avSym = if (info.yahoo.contains(".")) info.yahoo else info.symbol
        val url = StringBuilder("https://www.alphavantage.co/query?function=$fn&symbol=")
            .append(URLEncoder.encode(avSym, "UTF-8"))
        if (interval.isNotBlank()) url.append("&interval=$interval")
        url.append("&outputsize=compact&apikey=").append(URLEncoder.encode(apiKey, "UTF-8"))
        val req = Request.Builder().url(url.toString()).header("User-Agent", "ChettrizAiTrader/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Alpha Vantage HTTP ${resp.code}")
            val body = resp.body?.string() ?: throw IOException("Alpha Vantage empty body")
            val json = JSONObject(body)
            if (json.has("Error Message")) throw IOException("Alpha Vantage: " + json.optString("Error Message").take(90))
            if (json.has("Note") || json.has("Information")) {
                throw IOException("Alpha Vantage: " + (json.optString("Note") + json.optString("Information")).take(90))
            }
            return parseAlphaVantage(json, interval)
        }
    }

    /** Parse Alpha Vantage JSON (org.json - used only on device, not unit tests). */
    fun parseAlphaVantage(json: JSONObject, interval: String): List<Candle> {
        val key = if (interval.isBlank()) "Time Series (Daily)" else "Time Series ($interval)"
        val series = json.optJSONObject(key) ?: throw IOException("Alpha Vantage series missing")
        val fmt = SimpleDateFormat(if (interval.isBlank()) "yyyy-MM-dd" else "yyyy-MM-dd HH:mm:ss", Locale.US)
        val keys = series.keys()
        val out = ArrayList<Candle>()
        while (keys.hasNext()) {
            val k = keys.next()
            val bar = series.optJSONObject(k) ?: continue
            val t = runCatching { fmt.parse(k)?.time ?: 0L }.getOrDefault(0L)
            out.add(
                Candle(
                    t,
                    bar.optString("1. open").toDoubleOrNull() ?: continue,
                    bar.optString("2. high").toDoubleOrNull() ?: continue,
                    bar.optString("3. low").toDoubleOrNull() ?: continue,
                    bar.optString("4. close").toDoubleOrNull() ?: continue,
                    bar.optString("5. volume").toDoubleOrNull()?.toLong() ?: 0L,
                )
            )
        }
        return out.sortedBy { it.time }
    }
}

/** Percent-change math shared by the heatmap and signals. */
object HeatCalc {

    fun tfMinutes(tf: String): Int = when (tf.lowercase()) {
        "1m" -> 1
        "15m" -> 15
        "30m" -> 30
        "60m", "1h" -> 60
        "1d", "daily" -> 1440
        else -> 5
    }

    /** Bars covering roughly one trading day at [tf] (NSE: 375 minutes/day). */
    fun dayLookback(tf: String): Int = when (tf.lowercase()) {
        "1m" -> 375
        "15m" -> 25
        "30m" -> 13
        "60m", "1h" -> 7
        "1d", "daily" -> 1
        else -> 75 // 5m
    }

    /** % change of last close vs close [dayLookback] bars ago (or first available). Pure - JVM testable. */
    fun changePct(candles: List<Candle>, timeframe: String = "1d"): Double {
        if (candles.size < 2) return 0.0
        val last = candles.last().close
        val idx = maxOf(0, candles.size - 1 - dayLookback(timeframe))
        val ref = candles[idx].close
        if (ref == 0.0 || !ref.isFinite() || !last.isFinite()) return 0.0
        return (last - ref) / ref * 100.0
    }
}
