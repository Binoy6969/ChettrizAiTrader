package com.chettriz.aitrader.core

import com.chettriz.aitrader.ui.UiState
import kotlin.math.roundToInt

/**
 * Chettriz CEO Agent — an executive persona that wraps the deterministic AiEngine with
 * CEO-style framing: portfolio health scoring, risk assessment, daily briefing, and
 * plain-language conversation about strategy, deployments, and broker setup.
 *
 * Everything is on-device, deterministic, no network, no LLM. Carries educational
 * disclaimers; nothing here is personalised investment advice.
 */
object CeoAgent {

    private const val CAPITAL_AT_RISK_PER_TRADE_PCT = 1.0

    /** Health score 0-100 plus executive summary and next-step recommendation. */
    data class CeoHealth(
        val score: Int, // 0-100
        val tier: String, // "Optimal" / "Caution" / "At Risk" / "Not Started"
        val summary: String,
        val recommendation: String,
        val riskLevel: String, // "Low" / "Medium" / "High"
        val capitalDeployed: Double,
        val capitalAvailable: Double,
        val openPositions: Int,
        val activeDeployments: Int,
        val totalPnl: Double,
    )

    /** Local number formatting (avoids cross-package dep on Fmt). */
    private fun fmt(x: Double?, decimals: Int = 2): String {
        if (x == null || !x.isFinite()) return "-"
        return String.format(java.util.Locale.US, "%,.${decimals}f", x)
    }

    private fun signedInr(v: Double): String {
        val sign = when {
            v > 0.005 -> "+"
            v < -0.005 -> "-"
            else -> ""
        }
        return sign + String.format(java.util.Locale.US, "₹%,.0f", kotlin.math.abs(v))
    }

    /** Unrealised P&L of one open position at [ltp]. */
    private fun posPnl(pos: OpenPosition, ltp: Double): Double =
        if (pos.side == "LONG") (ltp - pos.entryPrice) * pos.qty else (pos.entryPrice - ltp) * pos.qty

    /**
     * Executive portfolio health assessment from current UI state.
     */
    fun portfolioHealth(state: UiState): CeoHealth {
        val s = state
        val totalCapital = s.paperCash + s.realizedPnl +
            s.positions.values.sumOf { posPnl(it, s.prices[it.symbol] ?: it.entryPrice) }
        val deployed = s.deployments.count { it.status == DeploymentStatus.RUNNING }
        val open = s.positions.size
        val pnl = s.realizedPnl +
            s.positions.values.sumOf { posPnl(it, s.prices[it.symbol] ?: it.entryPrice) }
        val capitalDeployed = s.paperCash * 0.3 // heuristic: ~30% available capital earmarked for trading
        val capitalAvailable = s.paperCash

        // Score components
        var score = 50 // base
        if (s.strategies.isNotEmpty()) score += 15 else score -= 10
        if (s.backtestResults.isNotEmpty()) score += 15 else score -= 5
        if (deployed > 0) score += 10 else score -= 10
        if (s.watchlist.isNotEmpty()) score += 5
        if (s.alerts.any { it.enabled }) score += 5
        if (pnl >= 0) score += 10 else score -= 10
        if (s.liveOrdersEnabled) score -= 5 // live risk reduces safety score
        score = score.coerceIn(0, 100)

        val tier = when {
            score >= 80 -> "Optimal"
            score >= 60 -> "Caution"
            score >= 40 -> "At Risk"
            else -> "Not Started"
        }
        val riskLevel = when {
            score >= 80 -> "Low"
            score >= 60 -> "Medium"
            else -> "High"
        }

        val summary = buildString {
            append("Portfolio health: ")
            append(fmt(score.toDouble()))
            append("/100 — ")
            append(tier)
            append(". ")
            append(s.strategies.size)
            append(" strategy(ies), ")
            append(deployed)
            append(" active deployment(s), ")
            append(open)
            append(" open position(s). ")
            append("Net P&L ")
            append(signedInr(pnl))
            append(" on ")
            append(fmt(s.paperCash, 0))
            append(" paper capital.")
        }

        val recommendation = buildString {
            if (s.strategies.isEmpty()) {
                append("Create and backtest at least one strategy before deploying capital.")
            } else if (s.backtestResults.isEmpty()) {
                append("Backtest your strategies first — unbacktested rules should not go live.")
            } else if (deployed == 0 && s.strategies.isNotEmpty()) {
                append("Paper-deploy your best backtested strategy to begin live-simulated trading.")
            } else if (pnl < 0) {
                append("Review open positions and stop-losses. Consider reducing size until P&L turns positive.")
            } else {
                append("Healthy. Keep paper-trading, monitor drawdown, and only consider live broker keys after consistent paper profits.")
            }
        }

        return CeoHealth(
            score = score,
            tier = tier,
            summary = summary,
            recommendation = recommendation,
            riskLevel = riskLevel,
            capitalDeployed = capitalDeployed,
            capitalAvailable = capitalAvailable,
            openPositions = open,
            activeDeployments = deployed,
            totalPnl = pnl,
        )
    }

    /** Daily executive briefing — what the CEO should know this morning. */
    fun dailyBriefing(state: UiState): String {
        val s = state
        val health = portfolioHealth(s)
        val lines = mutableListOf<String>()
        lines.add("Good morning. Here is your Chettriz executive briefing.")
        lines.add(health.summary)
        lines.add(health.recommendation)

        // Symbol snapshot
        val symbols = (s.watchlist + listOf("NIFTY")).distinct().take(5)
        val briefLines = symbols.mapNotNull { sym ->
            val candles = s.candles[sym] ?: SyntheticMarket.candles(sym, 220, 5)
            if (candles.size >= 5) AiEngine.brief(sym, candles) else null
        }
        if (briefLines.isNotEmpty()) {
            lines.add("")
            lines.add("Market snapshot:")
            lines.addAll(briefLines)
        }

        // Deployment status
        val running = s.deployments.filter { it.status == DeploymentStatus.RUNNING }
        if (running.isNotEmpty()) {
            lines.add("")
            lines.add("Live paper deployments:")
            running.forEach { d ->
                val pos = s.positions[d.id]
                val pnlText = if (pos != null) {
                    val ltp = s.prices[pos.symbol] ?: pos.entryPrice
                    val p = posPnl(pos, ltp)
                    "${signedInr(p)} (${pos.side} ${pos.qty} @ ${fmt(pos.entryPrice)})"
                } else "no open position"
                lines.add("• ${d.strategyId}: ${d.status} — $pnlText")
            }
        }

        // Risk notes
        if (s.liveOrdersEnabled) {
            lines.add("")
            lines.add("WARNING: Live-order mode is ON. First live order goes to your broker keys; fills are then tracked locally. Verify in your broker app.")
        }
        if (s.alerts.any { it.enabled }) {
            lines.add("")
            lines.add("${s.alerts.count { it.enabled }} price alert(s) active — monitored only while this app is open.")
        }

        lines.add("")
        lines.add("Educational only — delayed/derived data, not financial advice.")
        return lines.joinToString("\n")
    }

    /** CEO-style conversational response using portfolio context. */
    fun ceoChat(message: String, state: UiState, lastBrief: String, lastBacktest: BacktestResult?): String {
        val t = message.lowercase()
        val health = portfolioHealth(state)

        when {
            t.contains("hello") || t.contains("hi") || t.contains("hey") || t.contains("good morning") ->
                return "Good morning. I'm the Chettriz CEO agent. Portfolio health is ${health.tier} (${health.score}/100). " +
                    "Ask me about portfolio health, risk, deployments, backtests, or brokers."

            t.contains("health") || t.contains("portfolio") || t.contains("score") || t.contains("status") ->
                return "${health.summary} ${health.recommendation} Risk level: ${health.riskLevel}."

            t.contains("risk") || t.contains("drawdown") || t.contains("exposure") ->
                return "CEO risk view: max 0.5-1% of capital per trade. Current open positions: ${health.openPositions}. " +
                    "Active deployments: ${health.activeDeployments}. Net P&L: ${signedInr(health.totalPnl)}. " +
                    "If drawdown exceeds 15%, reduce size before adding new capital."

            t.contains("brief") || t.contains("market") || t.contains("today") || t.contains("overview") ->
                return dailyBriefing(state)

            t.contains("backtest") || t.contains("coach") || t.contains("win rate") ->
                if (lastBacktest == null) {
                    return "No backtest result yet. Run a backtest first, then I can coach on win rate, drawdown, SL/TP gaps."
                } else {
                    return "Backtest coaching: " + AiEngine.coach(Strategy(
                        id = "ceo-probe", name = "Last backtested strategy",
                        symbol = "NIFTY", timeframe = "5m", capital = health.capitalAvailable, qty = 1,
                        direction = Direction.LONG_ONLY, slPct = 0.5, tpPct = 1.0, trailingPct = 0.3,
                        rule = Rule(Combine.AND, listOf(Condition(SeriesKind.EMA, 9, Op.CROSSES_ABOVE, SeriesKind.EMA, 21))),
                        enabled = true, createdAt = System.currentTimeMillis(), source = "ceo",
                    ), lastBacktest)
                }

            t.contains("broker") || t.contains("zerodha") || t.contains("upstox") || t.contains("angel") ||
                t.contains("fyers") || t.contains("dhan") || t.contains("groww") || t.contains("webhook") ->
                return "Paper trading needs no keys. For live orders add your own encrypted broker credentials in Brokers. " +
                    "Zerodha Kite Connect is paid; Angel One, Upstox, Fyers and Dhan need instrument-id mapping for some symbols; " +
                    "Groww has no general retail API yet — use Paper or Webhook there."

            t.contains("deploy") || t.contains("paper") || t.contains("live") ->
                if (state.deployments.isEmpty()) {
                    return "No deployments yet. Create a strategy, backtest it, then paper-deploy from the Strategy screen."
                } else {
                    return "${state.deployments.size} deployment(s): ${state.deployments.count { it.status == DeploymentStatus.RUNNING }} running, " +
                        "${state.deployments.count { it.status == DeploymentStatus.PAUSED }} paused, " +
                        "${state.deployments.count { it.status == DeploymentStatus.STOPPED }} stopped. " +
                        "Live mode is ${if (state.liveOrdersEnabled) "ON" else "OFF"}."
                }

            t.contains("create") || t.contains("make") || t.contains("build") || t.contains("strategy") ->
                return "Describe your strategy in plain English (e.g. \"buy BANKNIFTY when EMA 9 crosses above EMA 21, SL 0.4 TP 1.2\") " +
                    "and I will draft it. Then backtest, paper-deploy, and monitor."

            else -> {
                val brief = state.lastBrief.ifBlank { AiEngine.brief("NIFTY", SyntheticMarket.candles("NIFTY")) }
                return "I can help with: portfolio health, daily briefing, risk assessment, backtest coaching, " +
                    "deployment status, broker setup, or strategy creation. Try \"portfolio health\" or \"NIFTY brief\". " +
                    "(Current market context: ${brief.take(120)}...)"
            }
        }
    }
}
