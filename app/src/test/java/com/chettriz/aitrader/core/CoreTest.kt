package com.chettriz.aitrader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.runBlocking
import com.chettriz.aitrader.ui.OptionType
import com.chettriz.aitrader.ui.PayoffResult
import com.chettriz.aitrader.ui.optionsPayoff

/**
 * Pure-JVM unit tests for the core lane (models/indicators/backtest/synthetic/AI).
 * No Android APIs, no network, no org.json.
 */
class CoreTest {

    private fun candlesFromCloses(closes: List<Double>, startTime: Long = 1_700_000_000_000L): List<Candle> =
        closes.mapIndexed { i, c ->
            Candle(
                time = startTime + i * 300_000L,
                open = c,
                high = c,
                low = c,
                close = c,
                volume = 1_000L,
            )
        }

    private fun strategy(
        rule: Rule,
        direction: Direction = Direction.LONG_ONLY,
        slPct: Double = 0.0,
        tpPct: Double = 0.0,
        trailingPct: Double = 0.0,
        capital: Double = 100_000.0,
        qty: Int = 10,
    ): Strategy = Strategy(
        id = "test-strat",
        name = "Test",
        symbol = "NIFTY",
        timeframe = "5m",
        capital = capital,
        qty = qty,
        direction = direction,
        slPct = slPct,
        tpPct = tpPct,
        trailingPct = trailingPct,
        rule = rule,
    )

    private fun emaCrossRule(): Rule = Rule(
        Combine.AND,
        listOf(Condition(SeriesKind.EMA, 9, Op.CROSSES_ABOVE, SeriesKind.EMA, 21)),
    )

    // ---------------- indicators ----------------

    @Test
    fun sma_constantSeries_equalsConstantAfterWarmup() {
        val candles = candlesFromCloses(List(30) { 100.0 })
        val sma = Indicators.series(candles, SeriesKind.SMA, 5)
        assertEquals(30, sma.size)
        assertEquals(null, sma[3])
        assertEquals(100.0, sma[4]!!.toDouble(), 1e-9)
        assertEquals(100.0, sma[29]!!.toDouble(), 1e-9)
    }

    @Test
    fun ema_constantSeries_equalsConstantAfterWarmup() {
        val candles = candlesFromCloses(List(30) { 42.5 })
        val ema = Indicators.series(candles, SeriesKind.EMA, 10)
        assertEquals(null, ema[8])
        assertEquals(42.5, ema[9]!!.toDouble(), 1e-9)
        assertEquals(42.5, ema[29]!!.toDouble(), 1e-9)
    }

    @Test
    fun rsi_allGains_is100_allLosses_is0_flat_is50() {
        val up = candlesFromCloses((0 until 40).map { 100.0 + it * 2 })
        val down = candlesFromCloses((0 until 40).map { 200.0 - it * 2 })
        val flat = candlesFromCloses(List(40) { 100.0 })
        fun lastRsi(c: List<Candle>): Double =
            Indicators.series(c, SeriesKind.RSI, 14).last { it != null }!!.toDouble()
        assertEquals(100.0, lastRsi(up), 1e-9)
        assertEquals(0.0, lastRsi(down), 1e-9)
        assertEquals(50.0, lastRsi(flat), 1e-9)
    }

    @Test
    fun macd_nullBeforeIndex25_nonNullAfter() {
        val candles = candlesFromCloses((0 until 60).map { 100.0 + it * 0.7 })
        val macd = Indicators.series(candles, SeriesKind.MACD, 12)
        assertEquals(null, macd[24])
        assertTrue(macd[25] != null)
        assertTrue(macd[59] != null)
    }

    @Test
    fun evaluate_crossesAbove_firesOnTrendChange_andFalseAtStart() {
        // Flat, then a steady uptrend: EMA9 must cross above EMA21 somewhere.
        val closes = ArrayList<Double>()
        repeat(30) { closes.add(100.0) }
        for (i in 1..60) closes.add(100.0 + i * 1.5)
        val candles = candlesFromCloses(closes)
        assertFalse(Indicators.evaluate(emaCrossRule(), candles, 0))
        val firedAt = (0 until candles.size).firstOrNull { Indicators.evaluate(emaCrossRule(), candles, it) }
        assertTrue("expected an EMA9 crosses above EMA21 somewhere", firedAt != null)
    }

    // ---------------- synthetic market ----------------

    @Test
    fun synthetic_deterministic_seedEqual_andOhlcValid() {
        val a = SyntheticMarket.candles("NIFTY", 220, 5)
        val b = SyntheticMarket.candles("NIFTY", 220, 5)
        assertEquals(a, b)
        assertEquals(220, a.size)
        for (c in a) {
            assertTrue("high >= max(open,close): $c", c.high >= maxOf(c.open, c.close) - 1e-9)
            assertTrue("low <= min(open,close): $c", c.low <= minOf(c.open, c.close) + 1e-9)
            assertTrue(c.close.isFinite() && c.open > 0)
        }
    }

    @Test
    fun synthetic_nextPriceAndTickCandle_areSane() {
        val p = SyntheticMarket.nextPrice("NIFTY", 24_350.0)
        assertTrue(p > 0 && abs(p - 24_350.0) / 24_350.0 < 0.01)
        val prev = Candle(time = 1_000L, open = 100.0, high = 101.0, low = 99.0, close = 100.0, volume = 5L)
        val tick = SyntheticMarket.candleFromTick(prev, 103.0, 2_000L)
        assertEquals(103.0, tick.high, 1e-9)
        assertEquals(99.0, tick.low, 1e-9)
        assertEquals(103.0, tick.close, 1e-9)
        assertEquals(100.0, tick.open, 1e-9)
    }

    // ---------------- backtest ----------------

    @Test
    fun backtest_trendingCandles_atLeastOneTrade_finiteMetrics_equityStartsAtCapital() {
        val closes = ArrayList<Double>()
        repeat(40) { closes.add(10_000.0) }
        var price = 10_000.0
        for (i in 0 until 120) {
            price += 6.0 + kotlin.math.sin(i / 7.0) * 2.0
            closes.add(price)
        }
        val candles = candlesFromCloses(closes)
        val result = BacktestEngine.run(strategy(emaCrossRule()), candles)
        assertTrue("expected >= 1 trade, got ${result.totalTrades}", result.totalTrades >= 1)
        assertEquals(result.trades.size, result.totalTrades)
        assertTrue(result.netPnl.isFinite())
        assertTrue(result.returnPct.isFinite())
        assertTrue(result.winRate.isFinite())
        assertTrue(result.maxDrawdownPct.isFinite())
        assertTrue(result.sharpeApprox.isFinite())
        assertEquals(100_000.0, result.equityCurve.first(), 1e-9)
        assertEquals(result.totalTrades + 1, result.equityCurve.size)
    }

    @Test
    fun backtest_flatCandles_zeroTrades() {
        val candles = candlesFromCloses(List(100) { 500.0 })
        val result = BacktestEngine.run(strategy(emaCrossRule()), candles)
        assertEquals(0, result.totalTrades)
        assertEquals(0.0, result.netPnl, 1e-9)
        assertEquals(listOf(100_000.0), result.equityCurve)
    }

    @Test
    fun backtest_shortCandles_zeroResult() {
        val candles = candlesFromCloses(List(10) { 100.0 + it })
        val result = BacktestEngine.run(strategy(emaCrossRule()), candles)
        assertEquals(0, result.totalTrades)
        assertEquals(0.0, result.netPnl, 1e-9)
    }

    @Test
    fun backtest_stopLoss_firesWithReasonSL() {
        // Always-long signal (close > 0): enters at bar 1 open (100), price then
        // drops through the 1% SL (99) on bar 5.
        val candles = ArrayList<Candle>()
        for (i in 0 until 40) {
            val price = if (i < 5) 100.0 else 98.0
            val low = if (i == 5) 98.0 else price
            val high = if (i == 5) 100.0 else price
            candles.add(
                Candle(
                    time = 1_700_000_000_000L + i * 300_000L,
                    open = price, high = high, low = low, close = price, volume = 100L,
                ),
            )
        }
        val rule = Rule(Combine.AND, listOf(Condition(SeriesKind.CLOSE, 0, Op.GT, rightValue = 0.0)))
        val result = BacktestEngine.run(strategy(rule, slPct = 1.0), candles)
        assertTrue("expected at least one trade", result.totalTrades >= 1)
        assertEquals("SL", result.trades.first().reason)
        assertTrue(result.netPnl < 0)
    }

    @Test
    fun backtest_takeProfit_firesWithReasonTP() {
        val candles = ArrayList<Candle>()
        for (i in 0 until 40) {
            val price = if (i < 5) 100.0 else 102.0
            val high = if (i == 5) 102.0 else price
            candles.add(
                Candle(
                    time = 1_700_000_000_000L + i * 300_000L,
                    open = price, high = high, low = price, close = price, volume = 100L,
                ),
            )
        }
        val rule = Rule(Combine.AND, listOf(Condition(SeriesKind.CLOSE, 0, Op.GT, rightValue = 0.0)))
        val result = BacktestEngine.run(strategy(rule, tpPct = 1.0), candles)
        assertTrue("expected at least one trade", result.totalTrades >= 1)
        assertEquals("TP", result.trades.first().reason)
        assertTrue(result.trades.first().pnl > 0)
    }

    // ---------------- AI engine ----------------

    @Test
    fun ai_parseStrategy_findsSymbolEmaCrossSlTpQtyCapital() {
        val s = AiEngine.parseStrategy(
            "Buy BANKNIFTY when EMA 9 crosses above EMA 21, SL 0.4%, TP 1.2%, qty 50, capital 200000",
        )
        assertEquals("BANKNIFTY", s.symbol)
        assertEquals("ai", s.source)
        assertEquals(0.4, s.slPct, 1e-9)
        assertEquals(1.2, s.tpPct, 1e-9)
        assertEquals(50, s.qty)
        assertEquals(200_000.0, s.capital, 1e-9)
        assertTrue(s.name.startsWith("AI:"))
        val c = s.rule.conditions.firstOrNull { it.leftKind == SeriesKind.EMA }
        assertTrue("expected an EMA condition, got ${s.rule}", c != null)
        assertEquals(9, c!!.leftPeriod)
        assertEquals(Op.CROSSES_ABOVE, c.op)
        assertEquals(SeriesKind.EMA, c.rightKind)
        assertEquals(21, c.rightPeriod)
    }

    @Test
    fun ai_parseStrategy_rsiBelow() {
        val s = AiEngine.parseStrategy("NIFTY long when RSI below 30, short only no - wait just buy rsi below 30")
        val c = s.rule.conditions.firstOrNull { it.leftKind == SeriesKind.RSI }
        assertTrue("expected an RSI condition, got ${s.rule}", c != null)
        assertEquals(Op.LT, c!!.op)
        assertEquals(30.0, c.rightValue!!.toDouble(), 1e-9)
    }

    @Test
    fun ai_briefCoachChat_nonBlank_andDisclaimerOnMarketView() {
        val candles = SyntheticMarket.candles("NIFTY", 220, 5)
        val brief = AiEngine.brief("NIFTY", candles)
        assertTrue(brief.isNotBlank())
        assertTrue(brief.contains("NIFTY"))

        val trending = candlesFromCloses((0 until 120).map { 1000.0 + it * 3 })
        val result = BacktestEngine.run(strategy(emaCrossRule()), trending)
        val coach = AiEngine.coach(strategy(emaCrossRule(), slPct = 0.5, tpPct = 1.0), result)
        assertTrue(coach.isNotBlank())

        val chat1 = AiEngine.chat("hello")
        assertTrue(chat1.isNotBlank())
        val chat2 = AiEngine.chat("NIFTY brief please")
        assertTrue(chat2.isNotBlank())
        assertTrue(chat2.contains("not financial advice", ignoreCase = true))
        val chat3 = AiEngine.chat("how is the market today")
        assertTrue(chat3.contains("not financial advice", ignoreCase = true))
    }

    @Test
    fun paperEngine_opensAndExitsOnTp() {
        val engine = PaperEngine()
        engine.seed("NIFTY", SyntheticMarket.candles("NIFTY", 220, 5))
        val rule = Rule(Combine.AND, listOf(Condition(SeriesKind.CLOSE, 0, Op.GT, rightValue = 0.0)))
        val dep = Deployment(
            id = "dep-1",
            strategyId = "strat-1",
            strategyName = "AlwaysLong",
            symbol = "NIFTY",
            timeframe = "5m",
            mode = TradeMode.PAPER,
            brokerId = "PAPER",
            status = DeploymentStatus.RUNNING,
            capital = 100_000.0,
            qty = 10,
            direction = Direction.LONG_ONLY,
            slPct = 1.0,
            tpPct = 1.0,
            trailingPct = 0.0,
            rule = rule,
            deployedAt = 1_700_000_000_000L,
        )
        var time = 1_700_100_000_000L
        val (pos, events1) = engine.onTick(dep, null, 100.0, time)
        assertTrue(events1.any { it is EngineEvent.Opened })
        assertTrue(pos != null)
        time += 2_500L
        val (pos2, events2) = engine.onTick(dep, pos, 101.5, time)
        assertEquals(null, pos2)
        val closed = events2.filterIsInstance<EngineEvent.Closed>()
        assertEquals(1, closed.size)
        assertEquals("TP", closed[0].trade.reason)
        assertTrue(closed[0].trade.pnl > 0)

        val paused = dep.copy(status = DeploymentStatus.PAUSED)
        val (pos3, events3) = engine.onTick(paused, null, 100.0, time + 2_500L)
        assertEquals(null, pos3)
        assertTrue(events3.isEmpty())
    }

    @Test
    fun brokerCatalog_defsCoverAllIds() {
        assertEquals(BrokerId.values().size, BrokerCatalog.defs.size)
        for (id in BrokerId.values()) {
            assertEquals(id, BrokerCatalog.def(id).id)
        }
        assertTrue(BrokerCatalog.def(BrokerId.PAPER).fields.isEmpty())
        val groww = BrokerCatalog.def(BrokerId.GROWW).summary.lowercase()
        assertTrue(groww.contains("groww"))
        assertTrue(BrokerCatalog.def(BrokerId.DHAN).fields.any { it.key == "client_id" })
        assertTrue(BrokerCatalog.def(BrokerId.ANGEL_ONE).fields.any { it.key == "totp_secret" && !it.required })
    }

    @Test
    fun universe_searchFindsStocksAndGenericInfo() {
        assertTrue(Universe.search("reliance").any { it.symbol == "RELIANCE" })
        assertTrue(Universe.search("nifty").any { it.symbol == "NIFTY" })
        assertTrue(Universe.search("bank").any { it.symbol == "BANKNIFTY" })
        assertTrue(Universe.search("zzzqqq").isEmpty())
        assertEquals("TCS", Universe.find("TCS")?.symbol)
        assertEquals(null, Universe.find("NOPE123"))
        assertEquals("ABC.NS", Universe.genericInfo("ABC").yahoo)
        assertTrue(Universe.heatSymbols().contains("NIFTY"))
        assertTrue(Universe.heatSymbols().size >= 20)
    }

    @Test
    fun universe_searchAllFindsNSEAndBSE() {
        val rel = Universe.searchAll("RELIANCE")
        assertTrue(rel.any { it.symbol == "RELIANCE" && it.yahoo == "RELIANCE.NS" })
        assertTrue(rel.any { it.symbol == "RELIANCE.BO" && it.yahoo == "RELIANCE.BO" })
        val tcsBo = Universe.searchAll("TCS.BO")
        assertTrue(tcsBo.any { it.symbol == "TCS.BO" })
        assertEquals("TCS.BO", tcsBo.first().symbol)
        assertTrue(Universe.searchAll("infosys").any { it.symbol == "INFY" })
        val dupCheck = Universe.searchAll("bank")
        assertEquals(dupCheck.map { it.symbol }.distinct().size, dupCheck.size)
        assertTrue(Universe.searchAll("a", 50).size <= 50)
        assertTrue(Universe.searchAll("   ").isEmpty())
    }

    @Test
    fun universe_resolveAnyHandlesSuffixes() {
        val infyNs = Universe.resolveAny("INFY.NS")
        assertTrue(infyNs != null)
        assertEquals("INFY", infyNs!!.symbol)
        assertEquals("INFY.NS", infyNs.yahoo)
        val infyBo = Universe.resolveAny("INFY.BO")
        assertTrue(infyBo != null)
        assertEquals("INFY.BO", infyBo!!.symbol)
        assertEquals("INFY.BO", infyBo.yahoo)
        assertEquals("RELIANCE.BO", Universe.resolveAny("RELIANCE.BO")?.symbol)
        assertEquals("TCS", Universe.resolveAny(" tcs ")?.symbol)
        val generic = Universe.resolveAny("ZZZ999")
        assertTrue(generic != null)
        assertEquals("ZZZ999", generic!!.symbol)
        assertEquals("ZZZ999.NS", generic.yahoo)
        assertEquals(1000.0, generic.basePrice, 0.0)
        val genericBo = Universe.resolveAny("ZZZ999.BO")
        assertEquals("ZZZ999.BO", genericBo?.yahoo)
        assertEquals(null, Universe.resolveAny("  "))
    }

    @Test
    fun universe_stockCount() {
        assertTrue(Universe.allSymbols().size >= 200)
        assertTrue(Universe.universeStocks.size >= 500)
        assertTrue(Universe.bseStocks.size >= 200)
        assertTrue(Universe.allSymbols().any { it.symbol == "RELIANCE" })
        assertTrue(Universe.allSymbols().any { it.symbol == "RELIANCE.BO" })
        assertEquals("RELIANCE.BO", Universe.find("RELIANCE.BO")?.symbol)
        assertEquals("RELIANCE", Universe.find("RELIANCE")?.symbol)
        assertEquals("RELIANCE.BO", SyntheticMarket.info("RELIANCE.BO").yahoo)
        assertEquals(
            Universe.allSymbols().map { it.symbol }.distinct().size,
            Universe.allSymbols().size,
        )
    }

    @Test
    fun heatCalc_changePctAndTfMinutes() {
        val up = candlesFromCloses((1..101).map { 100.0 + it })
        assertEquals(0.5, HeatCalc.changePct(up, "1d"), 0.001)
        val flat = candlesFromCloses(List(50) { 100.0 })
        assertEquals(0.0, HeatCalc.changePct(flat, "5m"), 0.001)
        assertEquals(1, HeatCalc.tfMinutes("1m"))
        assertEquals(5, HeatCalc.tfMinutes("5m"))
        assertEquals(60, HeatCalc.tfMinutes("60m"))
        assertEquals(1440, HeatCalc.tfMinutes("1d"))
        assertEquals(0.0, HeatCalc.changePct(emptyList(), "1d"), 0.001)
    }

    @Test
    fun llmParsers_extractContent() {
        val openAi = """{"choices":[{"message":{"role":"assistant","content":"Hello CEO"}}]}"""
        assertEquals("Hello CEO", LlmClient.parseOpenAi(openAi))
        val gemini = """{"candidates":[{"content":{"parts":[{"text":"Gemini says hi"}]}}]}"""
        assertEquals("Gemini says hi", LlmClient.parseGemini(gemini))
        assertEquals("a\nb", LlmClient.unescapeJson("a\\nb"))
        assertEquals("say \"hi\"", LlmClient.unescapeJson("say \\\"hi\\\""))
        assertTrue(LlmCatalog.def("OPENAI").baseUrl.contains("openai"))
        assertTrue(LlmCatalog.def("GEMINI").gemini)
    }

    @Test
    fun stooqCsvParser_parsesRows() {
        val csv = "Date,Open,High,Low,Close,Volume\n" +
            "2026-01-01,100.0,110.0,95.0,105.0,1000\n" +
            "2026-01-02,105.0,112.0,101.0,108.0,1200\n"
        val rows = MarketDataFetcher.parseStooqCsv(csv)
        assertEquals(2, rows.size)
        assertEquals(108.0, rows.last().close, 0.001)
        assertEquals(112.0, rows.last().high, 0.001)
    }

    @Test
    fun dataSource_flags() {
        assertTrue(DataSource.ALPHA_VANTAGE.needsKey)
        assertFalse(DataSource.YAHOO.needsKey)
        assertFalse(DataSource.SYNTHETIC.needsKey)
        assertEquals("YAHOO", DataSource.YAHOO.name)
    }

    // ---------------- advanced indicators (Phase 1) ----------------

    @Test
    fun atr_positiveAfterWarmup_onTrendingFixture() {
        val candles = candlesFromCloses((0 until 40).map { 100.0 + it * 2 })
        val atr = Indicators.atr(candles, 14)
        assertEquals(40, atr.size)
        assertTrue(atr[12].isNaN())
        assertTrue(atr[13] > 0)
        assertTrue(atr.last() > 0)
    }

    @Test
    fun adx_strongUptrendAbove25() {
        val candles = candlesFromCloses((0 until 60).map { 100.0 + it * 3 })
        val r = Indicators.adx(candles, 14)
        assertEquals(60, r.adx.size)
        assertTrue("expected ADX>25 got ${r.adx.last()}", r.adx.last() > 25)
        assertTrue(r.plusDi.last() > r.minusDi.last())
    }

    @Test
    fun supertrend_belowCloses_onUptrend() {
        val candles = candlesFromCloses((0 until 60).map { 100.0 + it * 2 })
        val st = Indicators.supertrend(candles, 10, 3.0)
        assertEquals(60, st.size)
        assertTrue(st.last() < candles.last().close)
    }

    @Test
    fun bollinger_percentB_halfAtMid_andBandsOrdered() {
        val flat = candlesFromCloses(List(30) { 100.0 })
        val fb = Indicators.bollinger(flat, 20, 2.0)
        assertEquals(100.0, fb.mid.last(), 1e-9)
        assertEquals(0.5, fb.percentB.last(), 1e-9)
        val varying = candlesFromCloses((0 until 40).map { 100.0 + (it % 7) * 3.0 })
        val vb = Indicators.bollinger(varying, 20, 2.0)
        assertTrue(vb.upper.last() > vb.mid.last())
        assertTrue(vb.mid.last() > vb.lower.last())
        assertTrue(vb.percentB.last() > -0.01 && vb.percentB.last() < 1.01)
    }

    @Test
    fun vwap_flatEqualsPrice_andWithinLastBarRangeOtherwise() {
        val flat = candlesFromCloses(List(30) { 100.0 })
        assertEquals(100.0, Indicators.vwap(flat).last(), 1e-9)
        val candles = ArrayList<Candle>()
        for (i in 0 until 30) {
            val p = 100.0 + (i % 5)
            candles.add(Candle(1_700_000_000_000L + i * 300_000L, p, p + 1, p - 1, p, 1_000L))
        }
        // Wide last bar: VWAP of typicals must sit inside its [low, high].
        val last = candles.last()
        val wide = candles.dropLast(1) + last.copy(high = last.close + 50, low = last.close - 50)
        val v = Indicators.vwap(wide).last()
        assertTrue("vwap $v not in [${wide.last().low}, ${wide.last().high}]", v in wide.last().low..wide.last().high)
    }

    @Test
    fun stochastic_in0to100_andObvNonDecreasingRising() {
        val candles = candlesFromCloses((0 until 40).map { 100.0 + it * 1.5 })
        val s = Indicators.stochastic(candles, 14, 3)
        assertTrue(s.percentK.last { !it.isNaN() } in 0.0..100.0)
        assertTrue(s.percentD.last { !it.isNaN() } in 0.0..100.0)
        val obv = Indicators.obv(candles)
        for (i in 1 until obv.size) assertTrue(obv[i] >= obv[i - 1])
        val roc = Indicators.roc(candles, 10)
        assertTrue(roc[9].isNaN())
        assertTrue(roc.last() > 0)
    }

    // ---------------- metrics ----------------

    @Test
    fun metrics_maxDrawdownFixture_profitFactorExpectancy() {
        assertEquals(50.0, BacktestMetrics.maxDrawdownPct(listOf(100.0, 120.0, 60.0, 90.0)), 1e-9)
        assertEquals(2.0, BacktestMetrics.profitFactor(listOf(100.0, -50.0, 50.0, -25.0)), 1e-9)
        assertEquals(18.75, BacktestMetrics.expectancy(listOf(100.0, -50.0, 50.0, -25.0)), 1e-9)
        assertEquals(50.0, BacktestMetrics.winRate(listOf(100.0, -50.0, 50.0, -25.0)), 1e-9)
        assertEquals(0.0, BacktestMetrics.profitFactor(emptyList()), 1e-9)
        assertEquals(0.0, BacktestMetrics.expectancy(emptyList()), 1e-9)
    }

    @Test
    fun metrics_sharpePositiveRising_zeroFlat() {
        val rising = (0 until 60).map { 100.0 + it }
        assertTrue(BacktestMetrics.sharpe(rising) > 0)
        assertEquals(0.0, BacktestMetrics.sharpe(List(30) { 100.0 }), 1e-9)
        assertEquals(0.0, BacktestMetrics.sortino(List(30) { 100.0 }), 1e-9)
    }

    @Test
    fun monteCarlo_deterministicSameSeed_emptyZeros() {
        val pnls = listOf(100.0, -50.0, 200.0, -30.0, 80.0)
        val a = MonteCarlo.run(pnls, runs = 300, seed = 42)
        val b = MonteCarlo.run(pnls, runs = 300, seed = 42)
        assertEquals(a, b)
        assertEquals(300, a.runs)
        val e = MonteCarlo.run(emptyList())
        assertEquals(0.0, e.medianPnl, 1e-9)
        assertEquals(0.0, e.p5Pnl, 1e-9)
        assertEquals(0.0, e.p95Pnl, 1e-9)
    }

    // ---------------- charges ----------------

    @Test
    fun charges_intradayApprox83_deliveryMoreThanDouble() {
        val intra = IndianCharges.equityIntraday(100000.0, 100000.0)
        assertTrue("intraday total ${intra.total} not in 60..110", intra.total in 60.0..110.0)
        val del = IndianCharges.equityDelivery(100000.0, 100000.0)
        assertTrue("delivery ${del.total} should exceed 2x intraday ${intra.total}", del.total > intra.total * 2)
        assertTrue(IndianCharges.futures(1640000.0, 1640000.0).total > 0)
        assertTrue(IndianCharges.options(5000.0, 6000.0).total >= 0)
    }

    // ---------------- risk ----------------

    @Test
    fun risk_positionSizeAndKelly() {
        val sz = RiskCalc.positionSize(capital = 100000.0, riskPct = 0.01, entry = 1000.0, stop = 990.0)
        assertEquals(100, sz.qty)
        assertEquals(1000.0, sz.riskInr, 1e-9)
        assertEquals(100000.0, sz.capitalUsedInr, 1e-9)
        assertEquals(0, RiskCalc.positionSize(100000.0, 0.01, 1000.0, 1000.0).qty)
        assertEquals(100.0, RiskCalc.oneLotRiskInr(2.0, 50), 1e-9)
        assertEquals(0.4, RiskCalc.kelly(0.6, 200.0, 100.0), 0.02)
        assertEquals(0.0, RiskCalc.kelly(0.1, 100.0, 100.0), 1e-9)
        assertEquals(0.5, RiskCalc.kelly(0.9, 100.0, 100.0), 1e-9)
    }

    // ---------------- options ----------------

    @Test
    fun options_parityDeltaGammaAndImpliedVolRoundTrip() {
        val spot = 100.0; val strike = 100.0; val years = 1.0; val rate = 0.05; val vol = 0.25
        val call = OptionsMath.price(spot, strike, years, rate, vol, true)
        val put = OptionsMath.price(spot, strike, years, rate, vol, false)
        val parity = spot - strike * kotlin.math.exp(-rate * years)
        assertEquals(parity, call - put, 0.5)
        val g = OptionsMath.greeks(spot, strike, years, rate, vol, true)
        assertTrue("call delta ${g.delta} not in (0,1)", g.delta > 0 && g.delta < 1)
        assertTrue(g.gamma > 0)
        val iv = OptionsMath.impliedVol(call, spot, strike, years, rate, true)
        assertEquals(0.25, iv, 0.02)
        assertTrue(OptionsMath.expectedMove(spot, 0.25, 30.0) > 0)
        assertEquals(0.0, OptionsMath.impliedVol(0.0, spot, strike, years, rate, true), 1e-9)
    }

    // ---------------- scanner (feature batch #1) ----------------

    private fun momentumFixture(): List<Candle> {
        // 40 up (+1.0), 15 pullback (-1.2), 10 rally (+0.9): close>EMA20,
        // RSI14 ~62 and rising vs 3 bars ago, MACD above signal.
        val closes = ArrayList<Double>()
        var p = 100.0
        repeat(40) { p += 1.0; closes.add(p) }
        repeat(15) { p -= 1.2; closes.add(p) }
        repeat(10) { p += 0.9; closes.add(p) }
        return candlesFromCloses(closes)
    }

    @Test
    fun scannerMomentumFindsUptrend() {
        val candles = momentumFixture()
        assertTrue(candles.size >= 60)
        val hits = Scanner.scan(
            ScanPreset.MOMENTUM,
            mapOf("UP" to candles),
        ) { "Uptrend Corp" }
        assertEquals(1, hits.size)
        val hit = hits.first()
        assertEquals("UP", hit.symbol)
        assertEquals("Uptrend Corp", hit.label)
        assertTrue(hit.detail.contains("RSI"))
        assertTrue(hit.price > 0.0)
        assertTrue(hit.changePct.isFinite())
        // A downtrend should not produce a momentum hit.
        val down = candlesFromCloses((0 until 70).map { 300.0 - it * 2.0 })
        assertTrue(Scanner.scan(ScanPreset.MOMENTUM, mapOf("DOWN" to down)) { it }.isEmpty())
    }

    @Test
    fun scannerBreakoutNeedsVolume() {
        fun series(lastVolume: Long): List<Candle> {
            val base = (0 until 60).map { i ->
                Candle(
                    time = 1_700_000_000_000L + i * 86_400_000L,
                    open = 100.0, high = 100.0, low = 100.0, close = 100.0, volume = 1_000L,
                )
            }
            val last = Candle(
                time = 1_700_000_000_000L + 60 * 86_400_000L,
                open = 100.0, high = 105.0, low = 100.0, close = 105.0, volume = lastVolume,
            )
            return base + last
        }
        val withSpike = Scanner.scan(ScanPreset.BREAKOUT_20, mapOf("BRK" to series(2_500L))) { it }
        assertEquals(1, withSpike.size)
        assertTrue(withSpike.first().detail.contains("20-bar"))
        val withoutSpike = Scanner.scan(ScanPreset.BREAKOUT_20, mapOf("BRK" to series(1_000L))) { it }
        assertTrue("breakout without volume spike must not hit", withoutSpike.isEmpty())
        // All-zero volume series passes the volume condition on price alone.
        val zeroVol = (0 until 60).map { i ->
            Candle(1_700_000_000_000L + i * 86_400_000L, 100.0, 100.0, 100.0, 100.0, 0L)
        } + Candle(1_700_000_000_000L + 60 * 86_400_000L, 100.0, 105.0, 100.0, 105.0, 0L)
        assertEquals(1, Scanner.scan(ScanPreset.BREAKOUT_20, mapOf("ZV" to zeroVol)) { it }.size)
    }

    @Test
    fun scannerSkipsShortSeries() {
        val short = momentumFixture().take(59)
        assertEquals(59, short.size)
        val data = mapOf("SHORT" to short)
        for (preset in ScanPreset.entries) {
            assertTrue("${preset.name} should skip <60 candles", Scanner.scan(preset, data) { it }.isEmpty())
        }
        // Mixed map: valid symbol still scans while short symbol is skipped.
        val hits = Scanner.scan(ScanPreset.MOMENTUM, mapOf("SHORT" to short, "UP" to momentumFixture())) { it }
        assertEquals(listOf("UP"), hits.map { it.symbol })
    }

    // ---------------- XIRR & LTCG threshold (feature batch #1) ----------------

    @Test
    fun xirrKnownCase() {
        val day = 86_400_000L
        val flows = listOf(0L to -10_000.0, 365L * day to 11_000.0)
        val r = Xirr.xirr(flows)
        assertTrue("expected non-null xirr", r != null)
        assertEquals(0.10, r!!, 0.01)
        // Two-year doubling -> ~41.4% CAGR; still solved without Newton divergence.
        val twoYear = listOf(0L to -10_000.0, 730L * day to 20_000.0)
        val r2 = Xirr.xirr(twoYear)
        assertTrue(r2 != null)
        assertEquals(0.4142, r2!!, 0.01)
    }

    @Test
    fun xirrNullOnSingleSign() {
        val day = 86_400_000L
        assertTrue(Xirr.xirr(emptyList()) == null)
        assertTrue(Xirr.xirr(listOf(0L to -100.0)) == null)
        assertTrue(Xirr.xirr(listOf(0L to -100.0, day to -50.0)) == null)
        assertTrue(Xirr.xirr(listOf(0L to 100.0, day to 50.0)) == null)
        assertTrue(Xirr.xirr(listOf(0L to 0.0, day to 0.0)) == null)
        assertTrue(Xirr.xirr(listOf(0L to -100.0, day to 0.0)) == null)
    }

    @Test
    fun isLongTermThreshold() {
        val day = 86_400_000L
        val buy = 1_700_000_000_000L
        assertTrue(Xirr.isLongTerm(buy, buy + 365L * day))
        assertTrue(isLongTerm(buy, buy + 366L * day))
        assertFalse(Xirr.isLongTerm(buy, buy + 364L * day))
        assertFalse(Xirr.isLongTerm(buy, buy + 365L * day - 1L))
        assertFalse(Xirr.isLongTerm(0L, buy + 365L * day))
        assertFalse(Xirr.isLongTerm(buy, 0L))
    }

    // ---------------- backtest benchmark/alpha (feature batch #1) ----------------

    @Test
    fun backtest_benchmarkAndAlpha_overSameWindow() {
        // 200 -> 992 over the window: +396% buy-and-hold.
        val closes = (0 until 100).map { 200.0 + it * 8.0 }
        val candles = candlesFromCloses(closes)
        val result = BacktestEngine.run(strategy(emaCrossRule()), candles)
        val expectedBench = (closes.last() / closes.first() - 1.0) * 100.0
        assertEquals(expectedBench, result.benchmarkPct, 1e-9)
        assertEquals(396.0, result.benchmarkPct, 1e-6)
        assertEquals(result.returnPct - result.benchmarkPct, result.alphaPct, 1e-9)
    }

    // ---------------- chart helpers (candlestick chart) ----------------

    @Test
    fun chartMath_bullishBearishClassification_dojiCountsAsBullish() {
        val up = Candle(1L, open = 100.0, high = 105.0, low = 99.0, close = 104.0, volume = 10L)
        val down = Candle(2L, open = 104.0, high = 105.0, low = 98.0, close = 100.0, volume = 10L)
        val doji = Candle(3L, open = 100.0, high = 101.0, low = 99.0, close = 100.0, volume = 10L)
        assertTrue(ChartMath.isBullish(up))
        assertFalse(ChartMath.isBearish(up))
        assertFalse(ChartMath.isBullish(down))
        assertTrue(ChartMath.isBearish(down))
        assertTrue(ChartMath.isBullish(doji))
        assertFalse(ChartMath.isBearish(doji))
    }

    @Test
    fun chartMath_volumeSumAndMax() {
        val candles = listOf(
            Candle(1L, 100.0, 101.0, 99.0, 100.5, volume = 1_200L),
            Candle(2L, 100.5, 102.0, 100.0, 101.5, volume = 3_400L),
            Candle(3L, 101.5, 101.8, 99.5, 100.0, volume = 800L),
        )
        assertEquals(5_400L, ChartMath.volumeSum(candles))
        assertEquals(3_400L, ChartMath.maxVolume(candles))
        assertEquals(0L, ChartMath.volumeSum(emptyList()))
        assertEquals(0L, ChartMath.maxVolume(emptyList()))
    }

    @Test
    fun chartMath_priceBounds_useWickHighAndLow_andNullWhenEmpty() {
        val candles = listOf(
            Candle(1L, 100.0, 104.0, 98.0, 102.0, 10L),
            Candle(2L, 102.0, 109.0, 101.0, 105.0, 10L),
            Candle(3L, 105.0, 106.0, 95.5, 97.0, 10L),
        )
        val b = ChartMath.priceBounds(candles)
        assertTrue(b != null)
        assertEquals(95.5, b!!.low, 1e-9)
        assertEquals(109.0, b.high, 1e-9)
        assertEquals(13.5, b.span, 1e-9)
        assertEquals(null, ChartMath.priceBounds(emptyList()))
        assertEquals(null, ChartMath.paddedBounds(emptyList()))
    }

    @Test
    fun chartMath_paddedBounds_containAllPrices_andHandleFlatSeries() {
        val candles = listOf(
            Candle(1L, 100.0, 104.0, 98.0, 102.0, 10L),
            Candle(2L, 102.0, 109.0, 101.0, 105.0, 10L),
        )
        val padded = ChartMath.paddedBounds(candles, 0.08)!!
        assertTrue(padded.low < 98.0)
        assertTrue(padded.high > 109.0)
        assertEquals(109.0 - 98.0 + 2 * 11.0 * 0.08, padded.span, 1e-9)
        for (c in candles) {
            assertTrue(c.low in padded.low..padded.high)
            assertTrue(c.high in padded.low..padded.high)
        }
        val flat = ChartMath.paddedBounds(candlesFromCloses(List(5) { 100.0 }))!!
        assertTrue(flat.span > 0.0)
        assertTrue(100.0 in flat.low..flat.high)
        assertTrue(flat.low < 100.0 && flat.high > 100.0)
    }

    // ---------------- options payoff simulator (pure math, no core changes) ----------------

    @Test
    fun optionsPayoff_call_breakevenAndMaxLoss() {
        // Spot 24000, strike 24100, premium 60, qty 25 (long call)
        // intrinsic = max(0, 24000 - 24100) = 0; payoff = -60; P&L = -1500
        // breakeven = 24100 + 60 = 24160; max loss = 60 * 25 = 1500; max profit = uncapped
        val r = optionsPayoff(OptionType.CALL, 24000.0, 24100.0, 60.0, 25)
        assertEquals(24160.0, r.breakeven, 1e-9)
        assertEquals(-1500.0, r.currentPayoff, 1e-9)
        assertEquals(1500.0, r.maxLoss, 1e-9)
        assertTrue(r.maxProfit.isInfinite())
        // In-the-money at expiry: spot 24200 -> intrinsic 100 -> payoff 40 -> P&L 1000
        val itm = optionsPayoff(OptionType.CALL, 24200.0, 24100.0, 60.0, 25)
        assertEquals(1000.0, itm.currentPayoff, 1e-9)
        assertEquals(5, itm.rows.size)
    }

    @Test
    fun optionsPayoff_put_breakevenAndMaxLoss() {
        // Spot 24000, strike 23900, premium 40, qty 10 (long put)
        // intrinsic = max(0, 23900 - 24000) = 0; payoff = -40; P&L = -400
        // breakeven = 23900 - 40 = 23860; max loss = 400
        val r = optionsPayoff(OptionType.PUT, 24000.0, 23900.0, 40.0, 10)
        assertEquals(23860.0, r.breakeven, 1e-9)
        assertEquals(-400.0, r.currentPayoff, 1e-9)
        assertEquals(400.0, r.maxLoss, 1e-9)
        assertFalse(r.maxProfit.isInfinite())
        assertEquals(max(0.0, 23900.0 - 40.0) * 10, r.maxProfit, 1e-9)
        // In-the-money: spot 23800 -> intrinsic 100 -> payoff 60 -> P&L 600
        val itm = optionsPayoff(OptionType.PUT, 23800.0, 23900.0, 40.0, 10)
        assertEquals(600.0, itm.currentPayoff, 1e-9)
    }

    // ---------------- broker honesty flags (pre-network, no network needed) ----------------

    @Test
    fun broker_orderHonestyFlags_growwAlwaysFails() = runBlocking {
        val groww = BrokerClient.placeOrder(
            BrokerCatalog.def(BrokerId.GROWW),
            mapOf("api_key" to "x", "api_secret" to "y"),
            BrokerOrder(symbol = "NIFTY", side = "BUY", qty = 1),
        )
        assertFalse(groww.ok)
        assertTrue(groww.message.contains("Groww", ignoreCase = true))
        // testConnection also fails for Groww
        val growwConn = BrokerClient.testConnection(
            BrokerCatalog.def(BrokerId.GROWW),
            mapOf("api_key" to "x", "api_secret" to "y"),
        )
        assertFalse(growwConn.ok)
    }

    @Test
    fun broker_orderHonestyFlags_dhanFyersPreNetworkFail() = runBlocking {
        val order = BrokerOrder(symbol = "NIFTY", side = "BUY", qty = 1)
        val creds = mapOf("client_id" to "cid", "access_token" to "tok")
        for (id in listOf(BrokerId.DHAN, BrokerId.FYERS)) {
            val res = BrokerClient.placeOrder(BrokerCatalog.def(id), creds, order)
            assertFalse("${id} should fail pre-network", res.ok)
            assertTrue("${id} should mention instrument mapping", res.message.contains("instrument", ignoreCase = true) || res.message.contains("mapping", ignoreCase = true))
        }
    }
}
