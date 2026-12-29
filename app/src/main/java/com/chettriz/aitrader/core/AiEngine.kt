package com.chettriz.aitrader.core

import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * On-device, rule-based "AI" helpers: plain-English market briefs, backtest coaching,
 * natural-language strategy parsing and a keyword chat. Deterministic, no network,
 * no LLM. Market-view answers always carry an educational disclaimer; nothing here
 * claims to be live advice.
 */
object AiEngine {

    private fun fmt(x: Double?, decimals: Int = 2): String {
        if (x == null || !x.isFinite()) return "-"
        return String.format(Locale.US, "%,.${decimals}f", x)
    }

    private fun pct(x: Double?, decimals: Int = 2): String {
        if (x == null || !x.isFinite()) return "-"
        return String.format(Locale.US, "%.${decimals}f%%", x)
    }

    /**
     * One-paragraph brief: trend from EMA9 vs EMA21, RSI(14) zone, MACD sign,
     * recent momentum, and near-term support/resistance from the last 30 candles.
     * With fewer than 5 candles it still returns a short "not enough data" line.
     */
    fun brief(symbol: String, candles: List<Candle>): String {
        val sym = symbol.uppercase()
        if (candles.size < 5) {
            return "$sym: not enough candle data yet (${candles.size} bars) for a reliable brief. " +
                "Educational only - not financial advice."
        }
        val last = candles.size - 1
        val close = candles[last].close
        val ema9 = Indicators.series(candles, SeriesKind.EMA, 9).getOrNull(last)
        val ema21 = Indicators.series(candles, SeriesKind.EMA, 21).getOrNull(last)
        val rsi = Indicators.series(candles, SeriesKind.RSI, 14).getOrNull(last)
        val macd = Indicators.series(candles, SeriesKind.MACD, 12).getOrNull(last)

        val trend = when {
            ema9 != null && ema21 != null && ema9 > ema21 -> "uptrend (EMA9 above EMA21)"
            ema9 != null && ema21 != null && ema9 < ema21 -> "downtrend (EMA9 below EMA21)"
            else -> "sideways / mixed (EMA9 near EMA21)"
        }
        val rsiZone = when {
            rsi == null -> "RSI not available yet"
            rsi < 30 -> "oversold zone (<30) - mean-reversion bounces are often watched here"
            rsi > 70 -> "overbought zone (>70) - chasing fresh longs here is risky"
            rsi < 45 -> "soft / neutral-bearish zone"
            rsi > 55 -> "firm / neutral-bullish zone"
            else -> "neutral zone (30-70)"
        }
        val macdText = when {
            macd == null -> "MACD not available yet"
            macd > 0 -> "MACD positive (bullish momentum)"
            macd < 0 -> "MACD negative (bearish momentum)"
            else -> "MACD flat at zero"
        }
        val refIndex = maxOf(0, last - 20)
        val refClose = candles[refIndex].close
        val momentumPct = if (refClose != 0.0) (close - refClose) / refClose * 100 else null
        val recent = candles.subList(maxOf(0, candles.size - 30), candles.size)
        val support = recent.minOf { it.low }
        val resistance = recent.maxOf { it.high }

        return "$sym is in a $trend on this timeframe. Last close ${fmt(close)} vs EMA9 ${fmt(ema9)} " +
            "and EMA21 ${fmt(ema21)}. RSI(14) is ${fmt(rsi, 1)} - $rsiZone. $macdText. " +
            "Momentum over the last ${last - refIndex} bars is ${pct(momentumPct)}. " +
            "Near-term levels (last 30 bars): resistance ${fmt(resistance)}, support ${fmt(support)}. " +
            "Educational summary only - delayed/derived data, not financial advice."
    }

    /** Win-rate / drawdown aware coaching for a finished backtest. Always non-blank. */
    fun coach(s: Strategy, r: BacktestResult): String {
        val tips = ArrayList<String>()
        if (r.totalTrades < 10) {
            tips.add("Only ${r.totalTrades} trade(s) - too few to trust. Try a smaller timeframe (5m), a longer range, or looser entry rules.")
        }
        if (r.totalTrades > 0 && r.winRate < 35 && r.netPnl < 0) {
            tips.add("Win rate (${fmt(r.winRate, 1)}) and net PnL are both weak: the edge, if any, is not showing. Simplify to one trigger and re-test.")
        }
        if (r.maxDrawdownPct > 15) {
            tips.add("Max drawdown is ${fmt(r.maxDrawdownPct, 1)}% of peak equity - that is heavy. Reduce qty or capital at risk per trade, or tighten the stop-loss.")
        } else if (r.maxDrawdownPct > 8) {
            tips.add("Max drawdown of ${fmt(r.maxDrawdownPct, 1)}% is noticeable; check whether a tighter SL or smaller qty smooths it without killing returns.")
        }
        if (s.slPct <= 0.0) {
            tips.add("No stop-loss set. Add one (roughly 0.3-0.6% for index intraday, or about 1x ATR) - uncapped losers are how accounts blow up.")
        }
        if (s.tpPct <= 0.0 && s.trailingPct <= 0.0) {
            tips.add("No target or trailing stop: winners ride only until the signal flips or end of data. A trailing stop often improves expectancy.")
        }
        if (r.totalTrades >= 10 && r.winRate >= 55 && r.netPnl > 0) {
            tips.add("Win rate ${fmt(r.winRate, 1)} with positive net PnL (${fmt(r.netPnl)}) is promising. Before going live, check the same rules on a different symbol/timeframe - if it survives, it is more likely real.")
        }
        if (r.netPnl < 0 && r.grossProfit > 0) {
            tips.add("Gross profit is ${fmt(r.grossProfit)} but gross loss ${fmt(r.grossLoss)} outweighs it - the average loser is bigger than the average winner. Consider a profit-locking trailing stop.")
        }
        if (abs(r.sharpeApprox) < 0.5 && r.totalTrades >= 10 && r.netPnl > 0) {
            tips.add("Returns are positive but choppy (Sharpe approx ${fmt(r.sharpeApprox)}). Paper-deploy first and compare live paper fills with this backtest before risking real money.")
        }
        if (tips.isEmpty()) {
            tips.add("Risk shape looks reasonable (win rate ${fmt(r.winRate, 1)}, max drawdown ${fmt(r.maxDrawdownPct, 1)}%). Next step: paper-deploy it for a few sessions and compare live paper fills with this backtest before any live broker.")
        }
        return tips.joinToString(" ")
    }

    private fun detectSymbol(text: String, fallback: String): String {
        val upper = text.uppercase()
        val sorted = SyntheticMarket.symbols.sortedByDescending { it.symbol.length }
        for (s in sorted) {
            if (upper.contains(s.symbol)) return s.symbol
        }
        return fallback.uppercase()
    }

    private fun numberAfter(text: String, pattern: String): Double? {
        // (pattern is a fixed regex fragment from the call sites below)
        val m = Regex(pattern + "[^0-9]{0,12}(\\d+(?:\\.\\d+)?)").find(text) ?: return null
        return m.groupValues[1].toDoubleOrNull()
    }

    private fun describeCondition(c: Condition): String {
        fun seriesText(kind: SeriesKind, period: Int): String = when (kind) {
            SeriesKind.CLOSE -> "close"
            SeriesKind.EMA -> "EMA$period"
            SeriesKind.SMA -> "SMA$period"
            SeriesKind.RSI -> "RSI($period)"
            SeriesKind.MACD -> "MACD"
        }
        val opText = when (c.op) {
            Op.GT -> ">"
            Op.LT -> "<"
            Op.GTE -> ">="
            Op.LTE -> "<="
            Op.CROSSES_ABOVE -> "crosses above"
            Op.CROSSES_BELOW -> "crosses below"
        }
        val left = seriesText(c.leftKind, c.leftPeriod)
        val right = if (c.rightKind != null) {
            seriesText(c.rightKind, c.rightPeriod)
        } else {
            c.rightValue?.let { fmt(it) } ?: "?"
        }
        return "$left $opText $right"
    }

    fun describeRule(rule: Rule): String =
        if (rule.conditions.isEmpty()) "(no conditions)" else rule.conditions.joinToString(" ${rule.combine.name} ") { describeCondition(it) }

    /**
     * Parses a plain-English strategy description into a [Strategy].
     * Recognised patterns (case-insensitive):
     * - symbol: longest known symbol name in the text (e.g. BANKNIFTY before NIFTY)
     * - "ema 9 crosses above ema 21" / "ema9 above ema21"
     * - "rsi below 30" / "rsi > 60"
     * - "close above ema 50" / "close crosses above ema 50"
     * - "close > 24000" (constant right-hand side)
     * - "macd above 0" / "macd crosses below 0"
     * - "sl 0.5%", "tp 1.2%", "trailing 0.3%", "qty 50", "capital 200000"
     * - direction words: "short only"/"sell only", "both"/"buy and sell"/"long and short"
     * Multiple recognised conditions are combined with AND. With no recognised
     * pattern the fallback is EMA9 crosses above EMA21.
     */
    fun parseStrategy(text: String, defaultSymbol: String = "NIFTY"): Strategy {
        val raw = text.trim()
        val t = raw.lowercase()
        val symbol = detectSymbol(raw, defaultSymbol)

        val conditions = ArrayList<Condition>()

        // EMA cross / compare: ema <n> (crosses)? (above|below) ema <m>
        val emaCross = Regex("(?:ema|sma)\\s*(\\d+)\\s*(crosses\\s+)?(above|below|over|under|>|<)\\s*(?:ema|sma)\\s*(\\d+)").find(t)
        val emaKind = if (emaCross != null && t.substring(emaCross.range).startsWith("sma")) SeriesKind.SMA else SeriesKind.EMA
        if (emaCross != null) {
            val fast = emaCross.groupValues[1].toIntOrNull() ?: 9
            val slow = emaCross.groupValues[4].toIntOrNull() ?: 21
            val crosses = emaCross.groupValues[2].isNotBlank()
            val above = emaCross.groupValues[3] in listOf("above", "over", ">")
            val op = when {
                crosses && above -> Op.CROSSES_ABOVE
                crosses -> Op.CROSSES_BELOW
                above -> Op.GT
                else -> Op.LT
            }
            conditions.add(Condition(emaKind, fast, op, emaKind, slow))
        }

        // RSI compare: rsi (14)? (below|above|<|>) <n>
        val rsiMatch = Regex("rsi\\s*(?:\\(?\\d+\\)?)?\\s*(below|under|above|over|<|>|<=|>=)\\s*(\\d+(?:\\.\\d+)?)").find(t)
        if (rsiMatch != null) {
            val word = rsiMatch.groupValues[1]
            val value = rsiMatch.groupValues[2].toDoubleOrNull() ?: 30.0
            val op = when (word) {
                "below", "under", "<" -> Op.LT
                "<=" -> Op.LTE
                ">=" -> Op.GTE
                else -> Op.GT
            }
            conditions.add(Condition(SeriesKind.RSI, 14, op, rightValue = value))
        }

        // Close vs EMA (only if not already the EMA-cross left side handled above).
        val closeEma = Regex("close\\s*(crosses\\s+)?(above|below|over|under|>|>=|<|<=)\\s*(?:ema|sma)\\s*(\\d+)").find(t)
        if (closeEma != null) {
            val crosses = closeEma.groupValues[1].isNotBlank()
            val word = closeEma.groupValues[2]
            val period = closeEma.groupValues[3].toIntOrNull() ?: 50
            val kind = if (closeEma.value.contains("sma")) SeriesKind.SMA else SeriesKind.EMA
            val op = when {
                crosses && (word == "above" || word == "over" || word == ">") -> Op.CROSSES_ABOVE
                crosses -> Op.CROSSES_BELOW
                word == "below" || word == "under" || word == "<" -> Op.LT
                word == "<=" -> Op.LTE
                word == ">=" -> Op.GTE
                else -> Op.GT
            }
            conditions.add(Condition(SeriesKind.CLOSE, 0, op, kind, period))
        }

        // Close vs constant (not followed by an EMA reference - that was handled above).
        if (closeEma == null) {
            val closeConst = Regex("close\\s*(above|below|over|under|>|>=|<|<=)\\s*(\\d+(?:\\.\\d+)?)").find(t)
            if (closeConst != null) {
                val word = closeConst.groupValues[1]
                val value = closeConst.groupValues[2].toDoubleOrNull()
                if (value != null) {
                    val op = when (word) {
                        "below", "under", "<" -> Op.LT
                        "<=" -> Op.LTE
                        ">=" -> Op.GTE
                        else -> Op.GT
                    }
                    conditions.add(Condition(SeriesKind.CLOSE, 0, op, rightValue = value))
                }
            }
        }

        // MACD vs zero.
        val macdMatch = Regex("macd\\s*(crosses\\s+)?(above|below|over|under|>|<)\\s*0").find(t)
        if (macdMatch != null && conditions.none { it.leftKind == SeriesKind.MACD }) {
            val crosses = macdMatch.groupValues[1].isNotBlank()
            val above = macdMatch.groupValues[2] in listOf("above", "over", ">")
            val op = when {
                crosses && above -> Op.CROSSES_ABOVE
                crosses -> Op.CROSSES_BELOW
                above -> Op.GT
                else -> Op.LT
            }
            conditions.add(Condition(SeriesKind.MACD, 0, op, rightValue = 0.0))
        }

        if (conditions.isEmpty()) {
            conditions.add(Condition(SeriesKind.EMA, 9, Op.CROSSES_ABOVE, SeriesKind.EMA, 21))
        }

        val both = t.contains("both") ||
            (t.contains("buy") && t.contains("sell")) ||
            t.contains("long and short") || t.contains("long-short") || t.contains("long/short")
        val shortOnly = t.contains("short only") || t.contains("sell only")
        val direction = when {
            both -> Direction.LONG_SHORT
            shortOnly -> Direction.SHORT_ONLY
            else -> Direction.LONG_ONLY
        }

        val slPct = numberAfter(t, "(?:sl|stop[- ]?loss)") ?: 0.5
        val tpPct = numberAfter(t, "(?:tp|target|take[- ]?profit)") ?: 1.0
        val trailingPct = numberAfter(t, "trail") ?: 0.3
        val qty = numberAfter(t, "(?:qty|quantity)")?.toInt()
            ?: if (symbol in listOf("NIFTY", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY")) 25 else 1
        val capital = numberAfter(t, "capital") ?: 100000.0

        val timeframe = when {
            t.contains("15m") || t.contains("15 min") -> "15m"
            t.contains("1d") || t.contains("daily") || t.contains("1 day") -> "1d"
            else -> "5m"
        }

        val nameWords = raw.split(Regex("\\s+")).filter { it.isNotBlank() }.take(6).joinToString(" ")
        val name = "AI: " + (nameWords.ifBlank { "EMA crossover" })

        return Strategy(
            id = "ai-" + UUID.randomUUID().toString(),
            name = name,
            symbol = symbol,
            timeframe = timeframe,
            capital = capital,
            qty = qty,
            direction = direction,
            slPct = slPct,
            tpPct = tpPct,
            trailingPct = trailingPct,
            rule = Rule(Combine.AND, conditions),
            enabled = true,
            createdAt = System.currentTimeMillis(),
            source = "ai",
        )
    }

    /**
     * Keyword chat. Market-view answers include an educational disclaimer and never
     * claim live data or personalised advice. [lastBrief] is reused when the caller
     * has one; otherwise a brief is generated from deterministic synthetic candles
     * for the symbol mentioned in the message (default NIFTY) - label that as
     * simulated data in the UI.
     */
    fun chat(message: String, lastBrief: String = "", lastResult: BacktestResult? = null): String {
        val t = message.lowercase()
        val symbol = detectSymbol(message, "NIFTY")

        val marketView = t.contains("brief") || t.contains("market") || t.contains("today") ||
            t.contains("overview") || t.contains("trend") || t.contains("rsi") || t.contains("macd") ||
            t.contains("nifty") || t.contains("banknifty") || t.contains("how is") || t.contains("how's")
        if (marketView) {
            val base = lastBrief.ifBlank { brief(symbol, SyntheticMarket.candles(symbol)) }
            return if (base.contains("not financial advice")) base
            else "$base (Educational only - not financial advice.)"
        }

        if (t.contains("backtest") || t.contains("coach") || t.contains("drawdown") || t.contains("win rate")) {
            if (lastResult == null) {
                return "No backtest result to coach on yet. Run a backtest on a strategy first, then ask me about it here " +
                    "and I will point out weak spots (trade count, win rate, drawdown, missing SL/TP)."
            }
            val probe = Strategy(
                id = "chat-probe", name = "Last backtested strategy", symbol = symbol, timeframe = "5m",
                capital = 100000.0, qty = 1, direction = Direction.LONG_ONLY,
                slPct = 0.5, tpPct = 1.0, trailingPct = 0.3,
                rule = Rule(Combine.AND, listOf(Condition(SeriesKind.EMA, 9, Op.CROSSES_ABOVE, SeriesKind.EMA, 21))),
            )
            return "Backtest coaching: " + coach(probe, lastResult)
        }

        if (t.contains("risk") || t.contains("position size") || t.contains("how much") || t.contains("qty")) {
            return "Position-sizing rule of thumb: risk at most 0.5-1% of capital per trade. " +
                "Qty = (capital x risk%) / (entry x SL%). Example: Rs 1,00,000 capital at 1% risk = Rs 1,000; " +
                "an index trade at 25,000 with a 0.4% SL risks Rs 100 per qty, so qty is about 10. " +
                "Use the capital + SL% fields in the strategy builder, and paper-trade first. Educational only - not financial advice."
        }

        if (t.contains("broker") || t.contains("zerodha") || t.contains("upstox") || t.contains("angel") ||
            t.contains("fyers") || t.contains("dhan") || t.contains("groww") || t.contains("webhook")
        ) {
            return "Paper trading works instantly with no keys. For live orders, add your own broker API credentials " +
                "in the Brokers tab - they are encrypted on this device. Angel One, Upstox, Fyers and Dhan need a " +
                "security/instrument id mapping for some symbols, Zerodha Kite Connect is a paid subscription, and " +
                "Groww does not offer a general retail trading API yet, so Paper or Webhook is recommended there. " +
                "The webhook option can relay signals as JSON to TradingView, Tradetron or your own server."
        }

        if (t.contains("create") || t.contains("make") || t.contains("build") || t.contains("generate") ||
            t.contains("strategy") || t.contains("buy when") || t.contains("sell when") || t.contains("draft")
        ) {
            val draft = parseStrategy(message, symbol)
            return "I drafted this from your description: ${draft.name} on ${draft.symbol} (${draft.timeframe}), " +
                "direction ${draft.direction.name}, rule: ${describeRule(draft.rule)}, " +
                "SL ${fmt(draft.slPct)}%, TP ${fmt(draft.tpPct)}%, trailing ${fmt(draft.trailingPct)}%, " +
                "qty ${draft.qty}, capital ${fmt(draft.capital, 0)}. " +
                "Review the rules, backtest the draft, then paper-deploy before considering any live broker."
        }

        if (t.contains("hello") || t.contains("hi") || t.contains("hey")) {
            return "Hello! Ask me for a market brief (try \"NIFTY brief\"), describe a strategy in plain English " +
                "(e.g. \"buy BANKNIFTY when EMA 9 crosses above EMA 21, SL 0.4 TP 1.2\"), or ask about backtests, " +
                "position sizing, or brokers."
        }

        return "I can help on-device with: (1) a market brief - type a symbol like \"NIFTY brief\"; " +
            "(2) a plain-English strategy draft - e.g. \"buy BANKNIFTY when EMA9 crosses above EMA21, SL 0.4 TP 1.2, qty 15\"; " +
            "(3) backtest coaching after you run a backtest; (4) position sizing; or (5) broker setup questions. Try one."
    }
}
