package com.chettriz.aitrader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chettriz.aitrader.core.AiEngine
import com.chettriz.aitrader.core.CeoAgent
import com.chettriz.aitrader.core.AppStore
import com.chettriz.aitrader.core.BacktestEngine
import com.chettriz.aitrader.core.BacktestResult
import com.chettriz.aitrader.core.BrokerClient
import com.chettriz.aitrader.core.BrokerCatalog
import com.chettriz.aitrader.core.BrokerId
import com.chettriz.aitrader.core.BrokerOrder
import com.chettriz.aitrader.core.BrokerStore
import com.chettriz.aitrader.core.Candle
import com.chettriz.aitrader.core.ClosedTrade
import com.chettriz.aitrader.core.Combine
import com.chettriz.aitrader.core.Condition
import com.chettriz.aitrader.core.Deployment
import com.chettriz.aitrader.core.DeploymentStatus
import com.chettriz.aitrader.core.Direction
import com.chettriz.aitrader.core.EngineEvent
import com.chettriz.aitrader.core.Indicators
import com.chettriz.aitrader.core.OpenPosition
import com.chettriz.aitrader.core.Op
import com.chettriz.aitrader.core.PaperEngine
import com.chettriz.aitrader.core.PriceAlert
import com.chettriz.aitrader.core.Rule
import com.chettriz.aitrader.core.ScanHit
import com.chettriz.aitrader.core.ScanPreset
import com.chettriz.aitrader.core.Scanner
import com.chettriz.aitrader.core.SeriesKind
import com.chettriz.aitrader.core.Xirr
import com.chettriz.aitrader.core.Strategy
import com.chettriz.aitrader.core.SyntheticMarket
import com.chettriz.aitrader.core.TradeMode
import com.chettriz.aitrader.core.AiRouter
import com.chettriz.aitrader.core.DataSource
import com.chettriz.aitrader.core.HeatCalc
import com.chettriz.aitrader.core.LlmCatalog
import com.chettriz.aitrader.core.LlmClient
import com.chettriz.aitrader.core.LlmMode
import com.chettriz.aitrader.core.LlmSettings
import com.chettriz.aitrader.core.LlmStore
import com.chettriz.aitrader.core.MarketDataFetcher
import com.chettriz.aitrader.core.Universe
import com.chettriz.aitrader.core.YahooFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min

data class SignalItemUi(
    val symbol: String,
    val title: String,
    val detail: String,
    val side: String, // BUY / SELL / ALERT
)

data class HeatItemUi(
    val symbol: String,
    val label: String,
    val changePct: Double,
    val price: Double,
)

data class UiState(
    val userName: String = "",
    val userPhone: String = "",
    val strategies: List<Strategy> = emptyList(),
    val deployments: List<Deployment> = emptyList(),
    val positions: Map<String, OpenPosition> = emptyMap(), // by deploymentId
    val trades: List<ClosedTrade> = emptyList(), // newest first
    val watchlist: List<String> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    val prices: Map<String, Double> = emptyMap(),
    val candles: Map<String, List<Candle>> = emptyMap(),
    val candleSource: Map<String, String> = emptyMap(),
    val paperCash: Double = 1_000_000.0,
    val realizedPnl: Double = 0.0,
    val signals: List<SignalItemUi> = emptyList(),
    val triggeredAlerts: List<String> = emptyList(),
    val lastBrief: String = "",
    val selectedSymbol: String = "NIFTY",
    val backtestResults: Map<String, BacktestResult> = emptyMap(), // by strategyId
    val lastBacktest: Pair<String, BacktestResult>? = null, // strategyId to result
    val brokerTestResults: Map<String, String> = emptyMap(), // BrokerId.name to text
    val brokerConfigured: Map<String, Boolean> = emptyMap(),
    val liveOrdersEnabled: Boolean = false,
    val chatMessages: List<Pair<Boolean, String>> = emptyList(), // isUser to text
    val ceoMessages: List<Pair<Boolean, String>> = emptyList(), // isUser to text — CEO agent
    val loadingBacktest: Boolean = false,
    val refreshingSymbols: Set<String> = emptySet(),
    val message: String? = null,
    val llmMode: LlmMode = LlmMode.OFFLINE,
    val llmProvider: String = "OPENROUTER",
    val llmModel: String = "",
    val llmBaseUrl: String = "",
    val llmConfigured: Boolean = false,
    val llmKeyHint: String = "",
    val llmTestResult: String = "",
    val dataSource: DataSource = DataSource.YAHOO,
    val chartTimeframe: String = "5m",
    val heatmap: List<HeatItemUi> = emptyList(),
    val loadingHeatmap: Boolean = false,
    val stockQuery: String = "",
    val stockResults: List<SyntheticMarket.SymbolInfo> = emptyList(),
    val indiaVix: Double? = null,
    val scanPreset: ScanPreset = ScanPreset.MOMENTUM,
    val scanResults: List<ScanHit> = emptyList(),
    val scanning: Boolean = false,
    val xirr: Double? = null,
    val realizedStcg: Double = 0.0,
    val realizedLtcg: Double = 0.0,
)

/** Unrealised P&L of one open position at [ltp] (charges already in entry/exit). */
fun unrealisedPnl(pos: OpenPosition, ltp: Double): Double {
    val raw = if (pos.side == "LONG") (ltp - pos.entryPrice) * pos.qty else (pos.entryPrice - ltp) * pos.qty
    return raw
}

fun UiState.unrealisedTotal(): Double =
    positions.values.sumOf { unrealisedPnl(it, prices[it.symbol] ?: it.entryPrice) }

fun intervalMinutes(timeframe: String): Int = when (timeframe.lowercase()) {
    "15m" -> 15
    "30m" -> 30
    "1d" -> 1440
    else -> 5
}

/** Plain-English India VIX regime label. Null/non-finite -> honest "unavailable". */
fun vixRegime(vix: Double?): String = when {
    vix == null || !vix.isFinite() -> "VIX unavailable"
    vix < 12.0 -> "Calm (trend weaker)"
    vix < 17.0 -> "Normal"
    vix < 25.0 -> "Elevated — smaller size"
    vix < 30.0 -> "Fear — A+ setups only"
    else -> "Crisis — stand aside"
}

/** Long-confluence grade for a 0..100 score. */
fun confluenceGrade(score: Int): String = when {
    score >= 80 -> "A+"
    score >= 70 -> "A"
    score >= 60 -> "B"
    score >= 40 -> "C — paper only"
    else -> "Avoid"
}

class TraderViewModel(app: Application) : AndroidViewModel(app) {

    private val appStore = AppStore(app)
    private val brokerStore = BrokerStore(app)
    private val llmStore = LlmStore(app)
    private val paperEngine = PaperEngine()
    private val lastKnown = HashMap<String, Double>()
    private var tickCount = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        var strategies = appStore.loadStrategies()
        if (strategies.isEmpty()) {
            strategies = seedTemplates().toMutableList()
            appStore.saveStrategies(strategies)
        }
        var watchlist = appStore.loadWatchlist()
        if (watchlist.isEmpty()) {
            watchlist = mutableListOf("NIFTY", "BANKNIFTY", "RELIANCE", "BTCUSD")
            appStore.saveWatchlist(watchlist)
        }
        val deployments = appStore.loadDeployments()
        val trades = appStore.loadTrades().sortedByDescending { it.exitTime }
        val alerts = appStore.loadAlerts()
        val paperCash = appStore.paperCash

        val wanted = (
            watchlist + deployments.map { it.symbol } + alerts.map { it.symbol } +
                strategies.map { it.symbol } + listOf("NIFTY", "BANKNIFTY", "RELIANCE", "BTCUSD")
            ).distinct().take(14)

        val candlesMap = LinkedHashMap<String, List<Candle>>()
        val pricesMap = LinkedHashMap<String, Double>()
        val sourceMap = LinkedHashMap<String, String>()
        for (sym in wanted) {
            val cs = SyntheticMarket.candles(sym, 220, 5)
            candlesMap[sym] = cs
            val last = cs.lastOrNull()?.close ?: SyntheticMarket.basePrice(sym)
            pricesMap[sym] = last
            lastKnown[sym] = last
            sourceMap[sym] = "Simulated"
            paperEngine.seed(sym, cs)
        }
        val brief = AiEngine.brief("NIFTY", candlesMap["NIFTY"].orEmpty())

        _state.value = UiState(
            userName = appStore.userName,
            userPhone = appStore.userPhone,
            strategies = strategies,
            deployments = deployments,
            trades = trades,
            watchlist = watchlist,
            alerts = alerts,
            prices = pricesMap,
            candles = candlesMap,
            candleSource = sourceMap,
            paperCash = paperCash,
            realizedPnl = trades.sumOf { it.pnl },
            lastBrief = brief,
            brokerConfigured = BrokerId.entries.associate { it.name to brokerStore.isConfigured(it) },
            liveOrdersEnabled = brokerStore.liveOrdersEnabled,
            llmMode = llmStore.load().mode,
            llmProvider = llmStore.load().provider,
            llmModel = llmStore.load().model,
            llmBaseUrl = llmStore.load().baseUrl,
            llmConfigured = llmStore.load().configured,
            llmKeyHint = llmStore.load().apiKeyHint,
            dataSource = llmStore.load().dataSource,
        )
        recomputeSignals()
        recomputePortfolioAnalytics()
        viewModelScope.launch {
            val targets = (watchlist + listOf("NIFTY")).distinct().take(6)
            targets.map { sym -> async { refreshSymbolInternal(sym) } }.awaitAll()
        }
        refreshVix()
        viewModelScope.launch {
            while (isActive) {
                delay(2500L)
                tick()
            }
        }
    }

    private fun seedTemplates(): List<Strategy> = listOf(
        Strategy(
            id = "tpl-ema-cross", name = "EMA 9/21 Cross", symbol = "NIFTY", timeframe = "5m",
            capital = 100_000.0, qty = 25, direction = Direction.LONG_ONLY,
            slPct = 1.0, tpPct = 2.0, trailingPct = 0.5,
            rule = Rule(Combine.AND, listOf(Condition(SeriesKind.EMA, 9, Op.CROSSES_ABOVE, SeriesKind.EMA, 21))),
            source = "template",
        ),
        Strategy(
            id = "tpl-rsi-bounce", name = "RSI Bounce + Trend", symbol = "BANKNIFTY", timeframe = "15m",
            capital = 100_000.0, qty = 15, direction = Direction.LONG_ONLY,
            slPct = 0.6, tpPct = 1.5, trailingPct = 0.4,
            rule = Rule(
                Combine.AND,
                listOf(
                    Condition(SeriesKind.RSI, 14, Op.LT, rightValue = 30.0),
                    Condition(SeriesKind.CLOSE, 0, Op.GT, SeriesKind.EMA, 50),
                ),
            ),
            source = "template",
        ),
        Strategy(
            id = "tpl-macd-both", name = "MACD Momentum — Both Ways", symbol = "RELIANCE", timeframe = "1d",
            capital = 100_000.0, qty = 15, direction = Direction.LONG_SHORT,
            slPct = 1.0, tpPct = 2.0, trailingPct = 0.5,
            rule = Rule(
                Combine.AND,
                listOf(
                    Condition(SeriesKind.MACD, 12, Op.GT, rightValue = 0.0),
                    Condition(SeriesKind.CLOSE, 0, Op.GT, SeriesKind.SMA, 20),
                ),
            ),
            source = "template",
        ),
    )

    // ---------------- ticker ----------------

    private fun tick() {
        val s = _state.value
        tickCount++
        val now = System.currentTimeMillis()
        val symbols = (s.watchlist + s.deployments.filter { it.status == DeploymentStatus.RUNNING }.map { it.symbol } +
            s.alerts.filter { it.enabled }.map { it.symbol }).distinct()

        val newPrices = s.prices.toMutableMap()
        val newCandles = s.candles.toMutableMap()
        val triggered = s.triggeredAlerts.toMutableList()
        val extraSignals = ArrayList<SignalItemUi>()

        for (sym in symbols) {
            val cur = newPrices[sym] ?: newCandles[sym]?.lastOrNull()?.close ?: SyntheticMarket.basePrice(sym)
            val prev = lastKnown[sym] ?: cur
            val next = SyntheticMarket.nextPrice(sym, cur)
            newPrices[sym] = next
            // fold into the displayed last candle so sparklines move
            val buffer = newCandles[sym]
            if (!buffer.isNullOrEmpty()) {
                val lastC = buffer.last()
                newCandles[sym] = buffer.dropLast(1) + SyntheticMarket.candleFromTick(lastC, next, now)
            }
            for (a in s.alerts) {
                if (!a.enabled || a.symbol != sym) continue
                val crossed = if (a.above) prev < a.threshold && next >= a.threshold
                else prev > a.threshold && next <= a.threshold
                if (crossed) {
                    val msg = "$sym crossed ${if (a.above) "above" else "below"} ${Fmt.price(a.threshold)} — now ${Fmt.price(next)}"
                    if (msg !in triggered) triggered.add(0, msg)
                    extraSignals.add(SignalItemUi(sym, "Price alert", msg, "ALERT"))
                }
            }
            lastKnown[sym] = next
        }

        val positions = s.positions.toMutableMap()
        val trades = s.trades.toMutableList()
        var paperCash = s.paperCash
        var tradesChanged = false

        for (d in s.deployments) {
            if (d.status != DeploymentStatus.RUNNING) continue
            val price = newPrices[d.symbol] ?: continue
            val (pos, events) = paperEngine.onTick(d, positions[d.id], price, now)
            if (pos != null) positions[d.id] = pos else positions.remove(d.id)
            for (e in events) {
                when (e) {
                    is EngineEvent.Opened -> extraSignals.add(
                        SignalItemUi(
                            e.position.symbol, "${d.strategyName} opened ${e.position.side}",
                            "${e.position.qty} qty at ${Fmt.price(e.position.entryPrice)} · ${d.mode.name}",
                            if (e.position.side == "LONG") "BUY" else "SELL",
                        ),
                    )
                    is EngineEvent.Closed -> {
                        trades.add(0, e.trade)
                        paperCash += e.trade.pnl
                        tradesChanged = true
                        val liveNote = if (d.mode == TradeMode.LIVE)
                            " Live deployment is tracked locally — verify this exit in your broker app." else ""
                        extraSignals.add(
                            SignalItemUi(
                                e.trade.symbol, "${d.strategyName} closed (${e.trade.reason})",
                                "${Fmt.signedInr(e.trade.pnl)} on ${e.trade.side} ${e.trade.qty} qty.$liveNote",
                                if (e.trade.pnl >= 0) "BUY" else "SELL",
                            ),
                        )
                    }
                }
            }
            // keep the VM candle view in sync with the engine buffer for this symbol
            newCandles[d.symbol] = paperEngine.candles(d.symbol)
        }

        if (tradesChanged) {
            appStore.paperCash = paperCash
            appStore.saveTrades(trades)
        }
        _state.update {
            it.copy(
                prices = newPrices,
                candles = newCandles,
                positions = positions,
                trades = trades,
                paperCash = paperCash,
                realizedPnl = trades.sumOf { t -> t.pnl },
                triggeredAlerts = triggered.take(6),
                signals = (extraSignals + it.signals).distinctBy { sig -> sig.symbol + sig.title + sig.detail }.take(12),
            )
        }
        if (tradesChanged) recomputePortfolioAnalytics()
        if (tickCount % 4 == 0) recomputeSignals()
    }

    private fun recomputeSignals() {
        val s = _state.value
        val out = ArrayList<SignalItemUi>()
        for (sym in s.watchlist.take(10)) {
            val cs = s.candles[sym] ?: continue
            if (cs.size < 30) continue
            val last = cs.size - 1
            val ema9 = Indicators.series(cs, SeriesKind.EMA, 9)
            val ema21 = Indicators.series(cs, SeriesKind.EMA, 21)
            val rsi = Indicators.series(cs, SeriesKind.RSI, 14).getOrNull(last)
            val macd = Indicators.series(cs, SeriesKind.MACD, 12)
            val ema50 = Indicators.series(cs, SeriesKind.EMA, 50).getOrNull(last)
            val close = cs[last].close
            val longScore = if (cs.size >= 60) confluenceScore(cs, s.indiaVix) else null
            fun sfx(side: String): String = confluenceSuffix(side, longScore)

            fun v(series: List<Double?>, i: Int): Double? = series.getOrNull(i)
            val e9 = v(ema9, last); val e9p = v(ema9, last - 1)
            val e21 = v(ema21, last); val e21p = v(ema21, last - 1)
            if (e9 != null && e9p != null && e21 != null && e21p != null) {
                if (e9p <= e21p && e9 > e21) out.add(SignalItemUi(sym, "EMA 9/21 bullish cross", "EMA9 crossed above EMA21 at ${Fmt.price(close)}" + sfx("BUY"), "BUY"))
                else if (e9p >= e21p && e9 < e21) out.add(SignalItemUi(sym, "EMA 9/21 bearish cross", "EMA9 crossed below EMA21 at ${Fmt.price(close)}" + sfx("SELL"), "SELL"))
            }
            if (rsi != null && rsi > 70) out.add(SignalItemUi(sym, "RSI overbought", "RSI(14) at ${Fmt.num(rsi, 0)} — fresh longs are risky here", "ALERT"))
            else if (rsi != null && rsi < 30) out.add(SignalItemUi(sym, "RSI oversold", "RSI(14) at ${Fmt.num(rsi, 0)} — bounce watch", "ALERT"))
            val mNow = macd.getOrNull(last); val mPrev = macd.getOrNull(last - 1)
            if (mNow != null && mPrev != null) {
                if (mPrev <= 0 && mNow > 0) out.add(SignalItemUi(sym, "MACD turned positive", "MACD crossed above zero" + sfx("BUY"), "BUY"))
                else if (mPrev >= 0 && mNow < 0) out.add(SignalItemUi(sym, "MACD turned negative", "MACD crossed below zero" + sfx("SELL"), "SELL"))
            }
            if (ema50 != null && e9 != null && e21 != null) {
                if (close > ema50 && e9 > e21) out.add(SignalItemUi(sym, "Trend up", "Close above EMA50 with EMA9 > EMA21" + sfx("BUY"), "BUY"))
                else if (close < ema50 && e9 < e21) out.add(SignalItemUi(sym, "Trend down", "Close below EMA50 with EMA9 < EMA21" + sfx("SELL"), "SELL"))
            }
            if (out.size >= 12) break
        }
        _state.update { it.copy(signals = (out + it.signals.filter { sig -> sig.symbol !in s.watchlist }).distinctBy { x -> x.symbol + x.title }.take(12)) }
    }

    /**
     * LONG confluence score 0..100 for the latest bar, built from five pillars:
     * trend (30), momentum (20), volume/VWAP (20), volatility (15), location (5).
     * Every input is NaN/null-guarded; missing data simply earns no points.
     * Veto caps (applied after summing): ADX<18 -> 45, close<VWAP -> 50,
     * India VIX >30 -> 55, VIX 25..30 -> 70. Never throws.
     */
    private fun confluenceScore(candles: List<Candle>, vix: Double?): Int {
        val n = candles.size
        if (n < 30) return 0
        val last = n - 1
        val close = candles[last].close
        if (!close.isFinite() || close <= 0.0) return 0
        val closes = Indicators.closes(candles)

        fun at(series: List<Double?>, i: Int): Double? =
            series.getOrNull(i)?.takeIf { it.isFinite() }

        fun dAt(series: List<Double>, i: Int): Double? =
            series.getOrNull(i)?.takeIf { it.isFinite() }

        var score = 0

        // ---- Trend (max 30) ----
        val ema20S = Indicators.ema(closes, 20)
        val ema50S = Indicators.ema(closes, 50)
        val ema200S = Indicators.ema(closes, 200)
        val e20 = at(ema20S, last)
        val e50 = at(ema50S, last)
        val e200 = at(ema200S, last)
        val e20Prev5 = at(ema20S, last - 5)
        if (e200 != null && close > e200) score += 5
        if (e20 != null && e50 != null && e200 != null && e20 > e50 && e50 > e200) score += 5
        val stNow = dAt(Indicators.supertrend(candles, 10, 3.0), last)
        if (stNow != null && close > stNow) score += 6
        val adxR = Indicators.adx(candles, 14)
        val adxNow = dAt(adxR.adx, last)
        val plusDi = dAt(adxR.plusDi, last)
        val minusDi = dAt(adxR.minusDi, last)
        if (adxNow != null && plusDi != null && minusDi != null && plusDi > minusDi) {
            if (adxNow >= 25.0) score += 7
            else if (adxNow >= 22.0) score += 4
        }
        if (e20 != null && e20Prev5 != null && e20 > e20Prev5) score += 4
        if (n >= 11) {
            val prev = candles.subList(n - 11, n - 1)
            val freshHigh = candles[last].high > prev.maxOf { it.high }
            val higherLow = candles[last].low > prev.minOf { it.low }
            if (freshHigh && higherLow) score += 3
        }

        // ---- Momentum (max 20) ----
        val rsiS = Indicators.rsi(closes, 14)
        val rsiNow = at(rsiS, last)
        val rsiPrev3 = at(rsiS, last - 3)
        if (rsiNow != null && rsiNow >= 50.0 && rsiNow <= 70.0) score += 5
        if (rsiNow != null && rsiPrev3 != null && rsiNow > rsiPrev3) score += 2
        val macdS = Indicators.macd(closes)
        val macdStart = macdS.indexOfFirst { it != null }
        val signalS: List<Double?> = if (macdStart >= 0) {
            val tail = macdS.subList(macdStart, n).map { it ?: 0.0 }
            val sig = Indicators.ema(tail, 9)
            List(n) { i -> if (i < macdStart) null else sig.getOrNull(i - macdStart) }
        } else {
            List(n) { null }
        }
        val macdNow = at(macdS, last)
        val signalNow = at(signalS, last)
        val histNow = if (macdNow != null && signalNow != null) macdNow - signalNow else null
        val macdPrev = at(macdS, last - 1)
        val signalPrev = at(signalS, last - 1)
        val histPrev = if (macdPrev != null && signalPrev != null) macdPrev - signalPrev else null
        if (macdNow != null && signalNow != null && macdNow > signalNow) score += 5
        if (histNow != null && histPrev != null && histNow > histPrev) score += 3
        val stoch = Indicators.stochastic(candles, 14, 3)
        val kNow = dAt(stoch.percentK, last)
        val dNow = dAt(stoch.percentD, last)
        if (kNow != null && dNow != null && kNow > dNow && kNow < 80.0) score += 3
        val rocNow = dAt(Indicators.roc(candles, 10), last)
        if (rocNow != null && rocNow > 0.0) score += 2

        // ---- Volume / VWAP (max 20) ----
        val vwapS = Indicators.vwap(candles)
        val vwapNow = dAt(vwapS, last)
        val vwapPrev = dAt(vwapS, last - 1)
        if (vwapNow != null && close > vwapNow) score += 7
        if (vwapNow != null && vwapPrev != null && vwapNow > vwapPrev) score += 3
        val lastVol = candles[last].volume.toDouble()
        val priorAvgVol = if (n >= 21) candles.subList(n - 21, n - 1).sumOf { it.volume }.toDouble() / 20.0 else 0.0
        val smaVol20 = if (n >= 20) candles.subList(n - 20, n).sumOf { it.volume }.toDouble() / 20.0 else 0.0
        if (priorAvgVol > 0.0 && lastVol > 1.2 * priorAvgVol) score += 6
        val obvS = Indicators.obv(candles)
        val obvNow = dAt(obvS, last)
        val obvEma20 = at(Indicators.ema(obvS, 20), last)
        if (obvNow != null && obvEma20 != null && obvNow > obvEma20) score += 2
        if (smaVol20 > 0.0 && lastVol > smaVol20) score += 2

        // ---- Volatility (max 15) ----
        val bb = Indicators.bollinger(candles, 20, 2.0)
        val pctB = dAt(bb.percentB, last)
        val widthNow = dAt(bb.widthPct, last)
        val widthPrev5 = dAt(bb.widthPct, last - 5)
        if (pctB != null && pctB >= 0.5 && pctB <= 1.0) score += 4
        if (widthNow != null && widthPrev5 != null && widthNow > widthPrev5) score += 4
        val atrS = Indicators.atr(candles, 14)
        val atrNow = dAt(atrS, last)
        val atrPrev50 = dAt(atrS, last - 50)
        if (atrNow != null && atrNow > 0.0) {
            val atrPct = atrNow / close * 100.0
            if (atrPct >= 0.2 && atrPct <= 3.0) score += 4
        }
        if (atrNow != null && atrPrev50 != null && atrNow > atrPrev50) score += 3

        // ---- Location (max 15): not extended vs EMA20, upper half of 20-bar range ----
        if (e20 != null && atrNow != null && atrNow > 0.0) {
            val distAtr = abs(close - e20) / atrNow
            if (distAtr <= 1.0) score += 10
            else if (distAtr <= 2.5) score += 5
        }
        if (n >= 20) {
            val win = candles.subList(n - 20, n)
            val rHigh = win.maxOf { it.high }
            val rLow = win.minOf { it.low }
            val rSize = rHigh - rLow
            if (rSize > 0.0 && (close - rLow) / rSize >= 0.5) score += 5
        }

        // ---- Veto caps ----
        if (adxNow != null && adxNow < 18.0) score = min(score, 45)
        if (vwapNow != null && close < vwapNow) score = min(score, 50)
        if (vix != null && vix.isFinite()) {
            if (vix > 30.0) score = min(score, 55)
            else if (vix >= 25.0) score = min(score, 70)
        }
        return score.coerceIn(0, 100)
    }

    /** Honest confluence wording appended to BUY/SELL signal details. Null score = thin data. */
    private fun confluenceSuffix(side: String, longScore: Int?): String = when (side) {
        "BUY" -> if (longScore == null) " · Confluence n/a (need 60+ bars)"
        else " · Confluence $longScore/100 (${confluenceGrade(longScore)})"
        "SELL" -> if (longScore == null) " · Confluence n/a (need 60+ bars)"
        else if (longScore >= 55) " · Long confluence $longScore/100 (counter-trend caution)"
        else " · Confluence ${100 - longScore}/100 short-side mirror"
        else -> ""
    }

    // ---------------- profile / general ----------------

    fun setUserName(name: String, phone: String) {
        appStore.userName = name.trim()
        appStore.userPhone = phone.trim()
        _state.update { it.copy(userName = name.trim(), userPhone = phone.trim()) }
    }

    fun selectSymbol(symbol: String) {
        val sym = symbol.uppercase()
        _state.update { it.copy(selectedSymbol = sym) }
        val cs = _state.value.candles[sym] ?: SyntheticMarket.candles(sym)
        _state.update { it.copy(lastBrief = AiEngine.brief(sym, cs)) }
    }

    fun refreshBrief(symbol: String) {
        val sym = symbol.uppercase()
        val cs = _state.value.candles[sym] ?: SyntheticMarket.candles(sym)
        _state.update { it.copy(selectedSymbol = sym, lastBrief = AiEngine.brief(sym, cs)) }
    }

    fun refreshSymbol(symbol: String) {
        viewModelScope.launch { refreshSymbolInternal(symbol.uppercase()) }
    }

    private suspend fun refreshSymbolInternal(symbol: String) {
        _state.update { it.copy(refreshingSymbols = it.refreshingSymbols + symbol) }
        try {
            val res = withContext(Dispatchers.IO) {
                MarketDataFetcher.fetch(
                    _state.value.dataSource,
                    symbol,
                    _state.value.chartTimeframe,
                    llmStore.load().marketApiKey,
                )
            }
            val fetched = res.candles
            if (fetched.size >= 30) {
                val trimmed = fetched.takeLast(300)
                val lastPrice = trimmed.last().close
                lastKnown[symbol] = lastPrice
                paperEngine.seed(symbol, trimmed)
                _state.update {
                    it.copy(
                        candles = it.candles + (symbol to trimmed),
                        prices = it.prices + (symbol to lastPrice),
                        candleSource = it.candleSource + (symbol to res.label),
                        lastBrief = if (it.selectedSymbol == symbol) AiEngine.brief(symbol, trimmed) else it.lastBrief,
                    )
                }
                recomputeSignals()
            }
        } catch (e: Exception) {
            // keep simulated candles; label stays honest
            _state.update {
                it.copy(candleSource = it.candleSource + (symbol to "Simulated"))
            }
        } finally {
            _state.update { it.copy(refreshingSymbols = it.refreshingSymbols - symbol) }
        }
    }

    // ---------------- India VIX ----------------

    /**
     * Fetches India VIX (Yahoo ^INDIAVIX, daily) and stores the last close in [UiState.indiaVix].
     * Failure keeps the previous reading (or null) — the UI then says "unavailable", never a fake value.
     */
    fun refreshVix() {
        viewModelScope.launch {
            try {
                val candles = withContext(Dispatchers.IO) { fetchVixCandles() }
                val close = candles.lastOrNull { it.close.isFinite() && it.close > 0.0 }?.close
                if (close != null) _state.update { it.copy(indiaVix = close) }
            } catch (e: Exception) {
                // offline / Yahoo error: leave indiaVix as-is (null stays "unavailable")
            }
        }
    }

    /**
     * Raw Yahoo chart call for ^INDIAVIX. YahooFetcher.fetch would route "^INDIAVIX" through
     * SyntheticMarket.info → Universe.genericInfo, which appends ".NS" (^INDIAVIX.NS = 404),
     * so we request the index ticker directly and reuse [YahooFetcher.parseChart].
     */
    private fun fetchVixCandles(): List<Candle> {
        val url = URL("https://query1.finance.yahoo.com/v8/finance/chart/%5EINDIAVIX?interval=1d&range=1mo&includePrePost=false")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) ChettrizAiTrader/1.0")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("Yahoo HTTP $code for ^INDIAVIX")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return YahooFetcher.parseChart(body)
        } finally {
            conn.disconnect()
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun dismissMessage() = _state.update { it.copy(message = null) }
    fun dismissTriggered(text: String) = _state.update { it.copy(triggeredAlerts = it.triggeredAlerts - text) }

    // ---------------- strategies ----------------

    fun saveStrategy(strategy: Strategy) {
        val list = _state.value.strategies.toMutableList()
        val idx = list.indexOfFirst { it.id == strategy.id }
        if (idx >= 0) list[idx] = strategy else list.add(0, strategy)
        appStore.saveStrategies(list)
        _state.update { it.copy(strategies = list) }
    }

    fun deleteStrategy(id: String) {
        val list = _state.value.strategies.filter { it.id != id }
        appStore.saveStrategies(list)
        _state.update {
            it.copy(
                strategies = list,
                backtestResults = it.backtestResults - id,
                lastBacktest = if (it.lastBacktest?.first == id) null else it.lastBacktest,
            )
        }
    }

    fun runBacktest(strategy: Strategy) {
        if (_state.value.loadingBacktest) return
        _state.update { it.copy(loadingBacktest = true) }
        viewModelScope.launch {
            try {
                val candlesUsed = try {
                    val res = withContext(Dispatchers.IO) {
                        MarketDataFetcher.fetch(
                            _state.value.dataSource,
                            strategy.symbol,
                            strategy.timeframe,
                            llmStore.load().marketApiKey,
                        )
                    }
                    val fetched = res.candles
                    if (fetched.size >= 30) {
                        val trimmed = fetched.takeLast(
                            if (strategy.timeframe.lowercase() == "1d") 800 else 400,
                        )
                        withContext(Dispatchers.Main) {
                            lastKnown[strategy.symbol] = trimmed.last().close
                            paperEngine.seed(strategy.symbol, trimmed)
                            _state.update {
                                it.copy(
                                    candles = it.candles + (strategy.symbol to trimmed),
                                    prices = it.prices + (strategy.symbol to trimmed.last().close),
                                    candleSource = it.candleSource + (strategy.symbol to res.label),
                                )
                            }
                        }
                        trimmed
                    } else SyntheticMarket.candles(strategy.symbol, 220, intervalMinutes(strategy.timeframe))
                } catch (e: Exception) {
                    SyntheticMarket.candles(strategy.symbol, 220, intervalMinutes(strategy.timeframe))
                }
                val result = withContext(Dispatchers.Default) { BacktestEngine.run(strategy, candlesUsed) }
                val brief = AiEngine.brief(strategy.symbol, candlesUsed)
                _state.update {
                    it.copy(
                        backtestResults = it.backtestResults + (strategy.id to result),
                        lastBacktest = strategy.id to result,
                        lastBrief = brief,
                        selectedSymbol = strategy.symbol,
                    )
                }
            } finally {
                _state.update { it.copy(loadingBacktest = false) }
            }
        }
    }

    fun coachFor(strategy: Strategy, result: BacktestResult): String = AiEngine.coach(strategy, result)

    // ---------------- deployments ----------------

    fun deploy(strategy: Strategy, mode: TradeMode, brokerId: BrokerId) {
        if (mode == TradeMode.LIVE) {
            if (brokerId == BrokerId.PAPER) {
                showMessage("Paper broker can't go live. Pick a real broker (Zerodha, Upstox, Angel One, Fyers, Dhan, Groww or Webhook) in the broker picker.")
                return
            }
            if (!brokerStore.liveOrdersEnabled) {
                showMessage("Live orders are switched OFF. Turn on the master switch in More → Brokers (it asks you to confirm) and configure ${brokerId.displayName} first. Nothing was deployed.")
                return
            }
            if (!brokerStore.isConfigured(brokerId)) {
                showMessage("${brokerId.displayName} is not configured yet. Add its keys in More → Brokers, run Test connection, then deploy live. Nothing was deployed.")
                return
            }
        }
        val deployment = Deployment(
            id = UUID.randomUUID().toString(),
            strategyId = strategy.id,
            strategyName = strategy.name,
            symbol = strategy.symbol,
            timeframe = strategy.timeframe,
            mode = mode,
            brokerId = brokerId.name,
            status = DeploymentStatus.RUNNING,
            capital = strategy.capital,
            qty = strategy.qty,
            direction = strategy.direction,
            slPct = strategy.slPct,
            tpPct = strategy.tpPct,
            trailingPct = strategy.trailingPct,
            rule = strategy.rule,
            deployedAt = System.currentTimeMillis(),
            note = if (mode == TradeMode.LIVE) "Live: placement order being sent…" else "",
        )
        val seedCandles = _state.value.candles[strategy.symbol]
            ?: SyntheticMarket.candles(strategy.symbol, 220, intervalMinutes(strategy.timeframe))
        paperEngine.seed(strategy.symbol, seedCandles)
        val list = _state.value.deployments + deployment
        appStore.saveDeployments(list)
        _state.update { it.copy(deployments = list, candles = it.candles + (strategy.symbol to seedCandles)) }

        if (mode == TradeMode.LIVE) {
            viewModelScope.launch {
                val def = BrokerCatalog.def(brokerId)
                val values = brokerStore.load(brokerId)
                val result = BrokerClient.placeOrder(
                    def, values,
                    BrokerOrder(symbol = strategy.symbol, side = "BUY", qty = strategy.qty),
                )
                val text = if (result.ok) "✓ ${result.message}" else "✗ ${result.message}"
                _state.update { st ->
                    val updated = st.deployments.map {
                        if (it.id == deployment.id) it.copy(note = "First live order: $text Local paper-tracking continues — verify fills in your broker app.") else it
                    }
                    appStore.saveDeployments(updated)
                    st.copy(
                        deployments = updated,
                        brokerTestResults = st.brokerTestResults + (brokerId.name to text),
                        message = "Live deploy sent to ${brokerId.displayName}: $text\n\nThis strategy now runs with local paper-tracking on this device. Always verify real fills in your broker app.",
                    )
                }
            }
        } else {
            showMessage("Paper deployment started for ${strategy.name} (${strategy.symbol}). It tracks ticks on this device with simulated fills.")
        }
    }

    fun pauseDeployment(id: String) = setDeploymentStatus(id, DeploymentStatus.PAUSED)
    fun resumeDeployment(id: String) = setDeploymentStatus(id, DeploymentStatus.RUNNING)

    private fun setDeploymentStatus(id: String, status: DeploymentStatus) {
        val list = _state.value.deployments.map { if (it.id == id) it.copy(status = status) else it }
        appStore.saveDeployments(list)
        _state.update { it.copy(deployments = list) }
    }

    fun stopDeployment(id: String) {
        forceClose(id, "EXIT")
        setDeploymentStatus(id, DeploymentStatus.STOPPED)
    }

    fun exitNow(id: String) = forceClose(id, "EXIT")

    /**
     * Emergency stop: stops EVERY active deployment (RUNNING or PAUSED) and force-closes any
     * open position it holds at the current price (reason EXIT). Persists via existing store calls.
     */
    fun killSwitch() {
        val active = _state.value.deployments.filter {
            it.status == DeploymentStatus.RUNNING || it.status == DeploymentStatus.PAUSED
        }
        if (active.isEmpty()) {
            showMessage("Kill switch: no active deployments to stop.")
            return
        }
        active.forEach { stopDeployment(it.id) }
        showMessage("Kill switch: all deployments stopped")
    }

    /**
     * Closes EVERY open position at the current price (reason EXIT), booking P&L to paper cash.
     * Deployments themselves keep their status. Safe no-op when nothing is open.
     */
    fun squareOffAll() {
        val open = _state.value.positions.keys.toList()
        if (open.isEmpty()) {
            showMessage("Square off: no open positions to exit.")
            return
        }
        open.forEach { exitNow(it) }
        showMessage("Square off: ${open.size} open position(s) exited at current price")
    }

    private fun forceClose(deploymentId: String, reason: String) {
        val s = _state.value
        val pos = s.positions[deploymentId] ?: return
        val deployment = s.deployments.firstOrNull { it.id == deploymentId }
        val price = s.prices[pos.symbol] ?: pos.entryPrice
        val raw = if (pos.side == "LONG") (price - pos.entryPrice) * pos.qty else (pos.entryPrice - price) * pos.qty
        val pnl = raw - 4.0
        val trade = ClosedTrade(
            id = UUID.randomUUID().toString(),
            strategyId = deployment?.strategyId ?: pos.deploymentId,
            strategyName = pos.strategyName,
            symbol = pos.symbol,
            side = pos.side,
            entryTime = pos.entryTime,
            exitTime = System.currentTimeMillis(),
            entryPrice = pos.entryPrice,
            exitPrice = price,
            qty = pos.qty,
            pnl = pnl,
            reason = reason,
        )
        val trades = listOf(trade) + s.trades
        val cash = s.paperCash + pnl
        appStore.paperCash = cash
        appStore.saveTrades(trades)
        _state.update {
            it.copy(
                positions = it.positions - deploymentId,
                trades = trades,
                paperCash = cash,
                realizedPnl = trades.sumOf { t -> t.pnl },
            )
        }
        recomputePortfolioAnalytics()
    }

    // ---------------- watchlist & alerts ----------------

    fun addToWatchlist(symbol: String) {
        val sym = symbol.uppercase()
        if (sym in _state.value.watchlist) return
        val list = _state.value.watchlist + sym
        appStore.saveWatchlist(list)
        val cs = _state.value.candles[sym] ?: SyntheticMarket.candles(sym, 220, 5)
        paperEngine.seed(sym, cs)
        val last = cs.lastOrNull()?.close ?: SyntheticMarket.basePrice(sym)
        lastKnown[sym] = last
        _state.update {
            it.copy(
                watchlist = list,
                candles = it.candles + (sym to cs),
                prices = it.prices + (sym to last),
                candleSource = it.candleSource + (sym to "Simulated"),
            )
        }
        recomputeSignals()
        viewModelScope.launch { refreshSymbolInternal(sym) }
    }

    fun removeFromWatchlist(symbol: String) {
        val list = _state.value.watchlist - symbol.uppercase()
        appStore.saveWatchlist(list)
        _state.update { it.copy(watchlist = list) }
        recomputeSignals()
    }

    fun addAlert(symbol: String, above: Boolean, threshold: Double) {
        if (threshold <= 0) {
            showMessage("Enter a valid alert price above zero.")
            return
        }
        val alert = PriceAlert(
            id = UUID.randomUUID().toString(),
            symbol = symbol.uppercase(),
            above = above,
            threshold = threshold,
        )
        val list = _state.value.alerts + alert
        appStore.saveAlerts(list)
        _state.update { it.copy(alerts = list) }
    }

    fun toggleAlert(id: String, enabled: Boolean) {
        val list = _state.value.alerts.map { if (it.id == id) it.copy(enabled = enabled) else it }
        appStore.saveAlerts(list)
        _state.update { it.copy(alerts = list) }
    }

    fun deleteAlert(id: String) {
        val list = _state.value.alerts.filter { it.id != id }
        appStore.saveAlerts(list)
        _state.update { it.copy(alerts = list) }
    }

    // ---------------- brokers ----------------

    fun brokerValues(id: BrokerId): Map<String, String> = brokerStore.load(id)
    fun brokerMasked(id: BrokerId): Map<String, String> = brokerStore.masked(id)

    fun saveBroker(id: BrokerId, values: Map<String, String>) {
        brokerStore.save(id, values)
        _state.update {
            it.copy(brokerConfigured = it.brokerConfigured + (id.name to brokerStore.isConfigured(id)))
        }
        showMessage("${id.displayName} keys saved — encrypted on this device (Android Keystore).")
    }

    fun wipeBroker(id: BrokerId) {
        brokerStore.wipe(id)
        _state.update {
            it.copy(
                brokerConfigured = it.brokerConfigured + (id.name to false),
                brokerTestResults = it.brokerTestResults - id.name,
            )
        }
        showMessage("${id.displayName} keys wiped from this device.")
    }

    fun setLiveOrdersEnabled(enabled: Boolean) {
        brokerStore.liveOrdersEnabled = enabled
        _state.update { it.copy(liveOrdersEnabled = enabled) }
    }

    fun testBroker(id: BrokerId) {
        _state.update { it.copy(brokerTestResults = it.brokerTestResults + (id.name to "Testing connection…")) }
        viewModelScope.launch {
            val result = BrokerClient.testConnection(BrokerCatalog.def(id), brokerStore.load(id))
            val text = if (result.ok) "✓ ${result.message}" else "✗ ${result.message}"
            _state.update { it.copy(brokerTestResults = it.brokerTestResults + (id.name to text)) }
        }
    }

    // ---------------- AI helper ----------------

    fun runWizard(text: String, defaultSymbol: String): Strategy = AiEngine.parseStrategy(text, defaultSymbol)

    fun sendChat(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        _state.update { it.copy(chatMessages = it.chatMessages + (true to trimmed) + (false to "Thinking…")) }
        viewModelScope.launch {
            val reply = try {
                withContext(Dispatchers.IO) {
                    AiRouter.assistantReply(llmStore.load(), trimmed, aiContext()) {
                        AiEngine.chat(trimmed, _state.value.lastBrief, _state.value.lastBacktest?.second)
                    }
                }
            } catch (e: Exception) {
                AiEngine.chat(trimmed, _state.value.lastBrief, _state.value.lastBacktest?.second)
            }
            _state.update { st ->
                val msgs = st.chatMessages.toMutableList()
                val idx = msgs.indexOfLast { !it.first && it.second == "Thinking…" }
                if (idx >= 0) msgs[idx] = false to reply else msgs.add(false to reply)
                st.copy(chatMessages = msgs)
            }
        }
    }

    // ---------------- CEO agent ----------------

    fun sendCeoChat(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        _state.update { it.copy(ceoMessages = it.ceoMessages + (true to trimmed) + (false to "Thinking…")) }
        viewModelScope.launch {
            val reply = try {
                withContext(Dispatchers.IO) {
                    AiRouter.ceoReply(llmStore.load(), trimmed, aiContext()) {
                        CeoAgent.ceoChat(
                            trimmed,
                            _state.value,
                            _state.value.lastBrief,
                            _state.value.lastBacktest?.second,
                        )
                    }
                }
            } catch (e: Exception) {
                CeoAgent.ceoChat(
                    trimmed,
                    _state.value,
                    _state.value.lastBrief,
                    _state.value.lastBacktest?.second,
                )
            }
            _state.update { st ->
                val msgs = st.ceoMessages.toMutableList()
                val idx = msgs.indexOfLast { !it.first && it.second == "Thinking…" }
                if (idx >= 0) msgs[idx] = false to reply else msgs.add(false to reply)
                st.copy(ceoMessages = msgs)
            }
        }
    }

    /** Portfolio/app context sent to an online LLM (and used by the offline brain). No secrets, no keys. */
    fun aiContext(): String {
        val s = _state.value
        return "User: ${s.userName.ifBlank { "Guest" }}. " +
            "Strategies: ${s.strategies.size}. Deployments: ${s.deployments.size}. " +
            "Open positions: ${s.positions.size}. " +
            "Realised P&L: ${fmtInrSafe(s.realizedPnl)}. Paper cash: ${fmtInrSafe(s.paperCash)}. " +
            "Watchlist: ${s.watchlist.take(12).joinToString(", ")}. " +
            "Market data source: ${s.dataSource.label}, chart timeframe: ${s.chartTimeframe}. " +
            "Latest brief: ${s.lastBrief.take(300)}"
    }

    private fun fmtInrSafe(x: Double): String = String.format(java.util.Locale.ENGLISH, "%,.0f", x)

    fun saveLlmSettings(
        mode: LlmMode,
        provider: String,
        model: String,
        baseUrl: String,
        apiKey: String,
        marketApiKey: String,
    ) {
        val existing = llmStore.load()
        val settings = LlmSettings(
            mode = mode,
            provider = provider,
            model = model.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim().ifBlank { existing.apiKey },
            marketApiKey = marketApiKey.trim().ifBlank { existing.marketApiKey },
            dataSource = _state.value.dataSource,
        )
        val savedOk = runCatching { llmStore.save(settings) }.isSuccess
        // Verify persistence by re-loading from encrypted storage (not just trusting the form values).
        val check = runCatching { llmStore.load() }.getOrNull()
        val persisted = savedOk && check != null && (check.configured || !settings.configured)
        val hint = settings.apiKey.trim().takeLast(4)
        _state.update {
            it.copy(
                llmMode = settings.mode,
                llmProvider = settings.provider,
                llmModel = settings.model,
                llmBaseUrl = settings.baseUrl,
                llmConfigured = check?.configured ?: settings.configured,
                llmKeyHint = if (settings.configured) hint else it.llmKeyHint,
                llmTestResult = when {
                    !savedOk -> "✗ Could not save on this device (secure storage error). Please try Save again."
                    settings.configured && persisted -> "✓ API key saved on this device (••••$hint). Tap Test connection to verify it works."
                    settings.configured -> "✗ Key did not persist after saving. Please re-paste it and tap Save again."
                    else -> ""
                },
            )
        }
        showMessage(if (!savedOk) "Could not save AI settings — secure storage error"
            else "AI settings saved · ${mode.label} · ${LlmCatalog.def(provider).label}" +
            if (settings.configured) " · key saved ••••$hint" else " · add an API key to enable online mode")
    }

    fun wipeLlmKey() {
        llmStore.wipeKeys()
        _state.update { it.copy(llmConfigured = false, llmKeyHint = "", llmTestResult = "") }
        showMessage("LLM + market API keys wiped from this device")
    }

    fun testLlm(
        provider: String,
        mode: LlmMode,
        model: String,
        baseUrl: String,
        apiKey: String,
        marketApiKey: String,
    ) {
        // Test exactly what is typed in the AI Settings form (blank key = keep saved key),
        // so the user does NOT have to tap Save first. The tested settings are also saved,
        // so a successful test leaves the app configured for online mode.
        val existing = llmStore.load()
        val settings = LlmSettings(
            mode = mode,
            provider = provider,
            model = model.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim().ifBlank { existing.apiKey },
            marketApiKey = marketApiKey.trim().ifBlank { existing.marketApiKey },
            dataSource = _state.value.dataSource,
        )
        if (!settings.configured) {
            _state.update {
                it.copy(llmTestResult = "✗ No API key yet. Paste your LLM API key in the field above, then tap Test connection (no need to Save first).")
            }
            return
        }
        runCatching { llmStore.save(settings.copy(apiKeyHint = settings.apiKey.trim().takeLast(4))) }
        _state.update {
            it.copy(
                llmMode = settings.mode,
                llmProvider = settings.provider,
                llmModel = settings.model,
                llmBaseUrl = settings.baseUrl,
                llmConfigured = true,
                llmKeyHint = settings.apiKey.trim().takeLast(4),
                llmTestResult = "Testing connection…",
            )
        }
        viewModelScope.launch {
            val text = try {
                val reply = withContext(Dispatchers.IO) { LlmClient.testConnection(settings) }
                "✓ Connected · ${LlmCatalog.def(settings.provider).label} · ${settings.effectiveModel}: ${reply.take(120)}"
            } catch (e: Exception) {
                "✗ ${e.message?.take(180) ?: "connection failed"}"
            }
            _state.update { it.copy(llmTestResult = text) }
        }
    }

    fun setDataSource(ds: DataSource) {
        llmStore.save(llmStore.load().copy(dataSource = ds))
        _state.update { it.copy(dataSource = ds) }
        showMessage("Market data source: ${ds.label} (chart refreshing)")
        refreshSymbol(_state.value.selectedSymbol)
    }

    fun setChartTimeframe(tf: String) {
        _state.update { it.copy(chartTimeframe = tf) }
        refreshSymbol(_state.value.selectedSymbol)
    }

    fun searchStocks(q: String) {
        _state.update {
            it.copy(
                stockQuery = q,
                stockResults = if (q.isBlank()) emptyList() else Universe.search(q),
            )
        }
    }

    /** Full-universe search: NSE + BSE, up to 50 matches (symbol or company label). */
    fun searchAllStocks(q: String) {
        _state.update {
            it.copy(
                stockQuery = q,
                stockResults = if (q.isBlank()) emptyList() else Universe.searchAll(q, 50),
            )
        }
    }

    /**
     * Resolves any typed ticker via [Universe.resolveAny] (exact NSE/BSE, .NS/.BO suffix,
     * bare ticker, or generic fallback). Selects + refreshes on success; messages on failure.
     */
    fun resolveSymbol(symbol: String): SyntheticMarket.SymbolInfo? {
        val raw = symbol.trim()
        val info = if (raw.isBlank()) null else Universe.resolveAny(raw)
        if (info == null) {
            showMessage("Symbol not found: $raw")
            return null
        }
        selectSymbol(info.symbol)
        refreshSymbol(info.symbol)
        return info
    }

    fun openStock(symbol: String) {
        val info = resolveSymbol(symbol) ?: return
        val sym = info.symbol
        addToWatchlist(sym)
        showMessage("Opened $sym — added to watchlist. See the Market tab chart.")
    }

    fun refreshHeatmap() {
        if (_state.value.loadingHeatmap) return
        _state.update { it.copy(loadingHeatmap = true) }
        viewModelScope.launch {
            val ds = _state.value.dataSource
            val key = llmStore.load().marketApiKey
            val syms = (_state.value.watchlist + Universe.heatSymbols()).distinct().take(36)
            val items = mutableListOf<HeatItemUi>()
            syms.chunked(6).forEach { chunk ->
                val results = chunk.map { sym ->
                    async(Dispatchers.IO) {
                        try {
                            val r = MarketDataFetcher.fetch(ds, sym, "1d", key)
                            val last = r.candles.lastOrNull()?.close ?: 0.0
                            HeatItemUi(sym, SyntheticMarket.info(sym).label, HeatCalc.changePct(r.candles, "1d"), last)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll()
                items.addAll(results.filterNotNull())
            }
            _state.update {
                it.copy(heatmap = items.sortedByDescending { h -> h.changePct }, loadingHeatmap = false)
            }
        }
    }

    /**
     * Recomputes realised STCG/LTCG split and XIRR from the closed-trade list.
     * Holding period uses [Xirr.isLongTerm] (>= 365 days) when the trade carries
     * both entry and exit timestamps; legacy sell-only records fall back to STCG.
     * The cash-flow series for XIRR approximates each round trip as
     * `-qty*entryPrice` at entry and `+qty*exitPrice` at exit (reversed for SHORT)
     * because [ClosedTrade] does not break out charges from PnL; XIRR is therefore
     * slightly optimistic. Cheap: the trade list is small.
     */
    fun recomputePortfolioAnalytics() {
        val trades = _state.value.trades
        var stcg = 0.0
        var ltcg = 0.0
        val flows = ArrayList<Pair<Long, Double>>(trades.size * 2)
        for (t in trades) {
            val hasWindow = t.entryTime > 0L && t.exitTime > 0L && t.exitTime >= t.entryTime
            if (hasWindow && Xirr.isLongTerm(t.entryTime, t.exitTime)) ltcg += t.pnl else stcg += t.pnl
            if (hasWindow && t.qty > 0 &&
                t.entryPrice > 0.0 && t.exitPrice > 0.0 &&
                t.entryPrice.isFinite() && t.exitPrice.isFinite()
            ) {
                val entryValue = t.entryPrice * t.qty
                val exitValue = t.exitPrice * t.qty
                if (t.side.equals("SHORT", ignoreCase = true)) {
                    flows.add(t.entryTime to entryValue)
                    flows.add(t.exitTime to -exitValue)
                } else {
                    flows.add(t.entryTime to -entryValue)
                    flows.add(t.exitTime to exitValue)
                }
            }
        }
        val xirrVal = Xirr.xirr(flows)
        _state.update {
            it.copy(
                xirr = xirrVal,
                realizedStcg = if (stcg.isFinite()) stcg else 0.0,
                realizedLtcg = if (ltcg.isFinite()) ltcg else 0.0,
            )
        }
    }

    fun setScanPreset(preset: ScanPreset) = _state.update { it.copy(scanPreset = preset) }

    /**
     * Runs [Scanner] over the watchlist + heatmap universe (max 28 symbols) using
     * daily candles from the selected data source. If a symbol's source falls back
     * to synthetic data it is still scanned; the fetch layer labels it honestly.
     */
    fun runScanner() {
        if (_state.value.scanning) return
        _state.update { it.copy(scanning = true) }
        viewModelScope.launch {
            try {
                val ds = _state.value.dataSource
                val key = llmStore.load().marketApiKey
                val syms = (_state.value.watchlist + Universe.heatSymbols()).distinct().take(28)
                val data = LinkedHashMap<String, List<Candle>>()
                syms.chunked(6).forEach { chunk ->
                    val results = chunk.map { sym ->
                        async(Dispatchers.IO) {
                            try {
                                val r = MarketDataFetcher.fetch(ds, sym, "1d", key)
                                sym to r.candles
                            } catch (e: Exception) {
                                null
                            }
                        }
                    }.awaitAll()
                    for (pair in results.filterNotNull()) {
                        if (pair.second.size >= Scanner.MIN_CANDLES) data[pair.first] = pair.second
                    }
                }
                val preset = _state.value.scanPreset
                val hits = withContext(Dispatchers.Default) {
                    Scanner.scan(preset, data) { sym -> SyntheticMarket.info(sym).label }
                }
                _state.update { it.copy(scanResults = hits, scanning = false) }
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    fun ceoHealth(): CeoAgent.CeoHealth = CeoAgent.portfolioHealth(_state.value)
}
