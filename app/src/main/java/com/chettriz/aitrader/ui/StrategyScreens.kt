package com.chettriz.aitrader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chettriz.aitrader.core.AiEngine
import com.chettriz.aitrader.core.BrokerId
import com.chettriz.aitrader.core.Combine
import com.chettriz.aitrader.core.Condition
import com.chettriz.aitrader.core.Direction
import com.chettriz.aitrader.core.Op
import com.chettriz.aitrader.core.Rule
import com.chettriz.aitrader.core.SeriesKind
import com.chettriz.aitrader.core.Strategy
import com.chettriz.aitrader.core.SyntheticMarket
import com.chettriz.aitrader.core.TradeMode
import java.util.UUID

@Composable
fun StrategiesScreen(
    state: UiState,
    vm: TraderViewModel,
    openBuilderToken: Int,
    onGoBrokers: () -> Unit,
    onGoPaper: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showBuilder by remember { mutableStateOf(false) }
    var builderInitial by remember { mutableStateOf<Strategy?>(null) }

    LaunchedEffect(openBuilderToken) {
        if (openBuilderToken > 0) {
            builderInitial = null
            showBuilder = true
        }
    }

    BackHandler(enabled = showBuilder || selectedId != null) {
        if (showBuilder) showBuilder = false else selectedId = null
    }

    if (showBuilder) {
        BuilderScreen(
            initial = builderInitial,
            vm = vm,
            onCancel = { showBuilder = false },
            onSaved = { saved ->
                showBuilder = false
                selectedId = saved.id
                vm.runBacktest(saved)
            },
        )
        return
    }

    val selected = state.strategies.firstOrNull { it.id == selectedId }
    if (selected != null) {
        StrategyDetail(
            state = state, vm = vm, strategy = selected,
            onBack = { selectedId = null },
            onEdit = { builderInitial = selected; showBuilder = true },
            onDeleted = { selectedId = null },
            onGoBrokers = onGoBrokers,
            onGoPaper = onGoPaper,
        )
        return
    }

    val filtered = state.strategies.filter {
        search.isBlank() || it.name.contains(search, true) || it.symbol.contains(search, true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialChip("ST", "strategies", sizeDp = 44, fontSize = 16)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strategies", color = InkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${state.strategies.size} saved · tap a card for backtest, deploy & coaching", color = InkSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Button(
                    onClick = { builderInitial = null; showBuilder = true },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(PlusIcon, contentDescription = "New strategy", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New strategy", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }
        }
        item {
            LabeledField(value = search, onValueChange = { search = it }, label = "Search by name or symbol")
        }
        if (filtered.isEmpty()) {
            item {
                EmptyState(
                    if (state.strategies.isEmpty()) "No strategies yet. Build one with the rule editor, or describe it in plain English and let the AI wizard draft it."
                    else "No strategies match “$search”. Try a different search.",
                    "Create a strategy",
                    { builderInitial = null; showBuilder = true },
                )
            }
        } else {
            items(filtered, key = { it.id }) { s ->
                AppCard(modifier = Modifier.fillMaxWidth().clickable { selectedId = s.id }) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(TrendIcon, sourceColor(s.source), sizeDp = 32, iconDp = 16)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.name, color = InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${s.symbol} · ${s.timeframe}", color = InkSecondary, fontSize = 11.sp, maxLines = 1)
                            }
                            Pill(s.source.uppercase(), sourceColor(s.source))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(AiEngine.describeRule(s.rule), color = InkSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${directionLabel(s.direction)} · Capital ${Fmt.inr(s.capital)} · Qty ${s.qty} · SL ${Fmt.plainPct(s.slPct)} · TP ${Fmt.plainPct(s.tpPct)}",
                            color = InkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        state.backtestResults[s.id]?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Last backtest: ", color = InkSecondary, fontSize = 12.sp)
                                Text(Fmt.signedInr(r.netPnl), color = pnlColor(r.netPnl), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("  ·  ${Fmt.pct(r.returnPct)}  ·  ${r.totalTrades} trades", color = InkSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        item {
            Text("Templates and AI drafts are starting points — always backtest and paper-deploy before considering live brokers.", color = InkSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StrategyDetail(
    state: UiState,
    vm: TraderViewModel,
    strategy: Strategy,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    onGoBrokers: () -> Unit,
    onGoPaper: () -> Unit,
) {
    var showDelete by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pendingBroker by remember { mutableStateOf<BrokerId?>(null) }
    var confirmBroker by remember { mutableStateOf<BrokerId?>(null) }
    val result = state.backtestResults[strategy.id]
    val coach = remember(strategy.id, result) { result?.let { vm.coachFor(strategy, it) } }
    val liveBrokers = BrokerId.entries.filter { it != BrokerId.PAPER }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(BackIcon, contentDescription = "Back to strategies", tint = InkPrimary, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strategy.name, color = InkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        IconChip(TrendIcon, sourceColor(strategy.source), sizeDp = 26, iconDp = 14)
                    }
                    Text("Created ${fmtDate(strategy.createdAt)} · source: ${strategy.source}", color = InkSecondary, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onEdit, border = BorderStroke(1.dp, DeskOutline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = InkPrimary),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Edit") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("${strategy.symbol} · ${strategy.timeframe}", SignalCyan)
                Pill(directionLabel(strategy.direction), InkPrimary)
                Pill(strategy.source.uppercase(), sourceColor(strategy.source))
            }
        }
        item {
            AppCard {
                SectionTitle("Rule")
                Text(AiEngine.describeRule(strategy.rule), color = InkPrimary, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Combine: ${strategy.rule.combine.name} · ${strategy.rule.conditions.size} condition(s)",
                    color = InkSecondary, fontSize = 12.sp,
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Capital", Fmt.inr(strategy.capital), "per deployment plan", modifier = Modifier.weight(1f))
                    StatCard("Quantity", strategy.qty.toString(), "fixed per trade", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Stop-loss", Fmt.plainPct(strategy.slPct), "from entry", modifier = Modifier.weight(1f))
                    StatCard("Target", Fmt.plainPct(strategy.tpPct), if (strategy.trailingPct > 0) "trailing ${Fmt.plainPct(strategy.trailingPct)}" else "no trailing", modifier = Modifier.weight(1f))
                }
            }
        }
        item {
            Button(
                onClick = { vm.runBacktest(strategy) },
                enabled = !state.loadingBacktest,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (state.loadingBacktest) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Running backtest…", fontWeight = FontWeight.Bold)
                } else {
                    Text("Run backtest", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Tries Yahoo (delayed) first; falls back to labelled simulated candles. Realistic Indian charges per trade (brokerage cap, STT, exchange, SEBI, GST, stamp, DP); drawdown measured mark-to-market.", color = InkSecondary, fontSize = 11.sp)
        }

        if (result != null) {
            item { SectionTitle("Backtest results") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Net P&L", Fmt.signedInr(result.netPnl), "gross +${Fmt.inr(result.grossProfit)} / −${Fmt.inr(result.grossLoss)}", valueColor = pnlColor(result.netPnl), modifier = Modifier.weight(1f))
                        StatCard("Return", Fmt.pct(result.returnPct), "on ${Fmt.inr(strategy.capital)} capital", valueColor = pnlColor(result.returnPct), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Win rate", Fmt.plainPct(result.winRate), "${result.trades.count { it.pnl > 0 }} winners", modifier = Modifier.weight(1f))
                        StatCard("Trades", result.totalTrades.toString(), "closed round-trips", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Max drawdown", Fmt.plainPct(result.maxDrawdownPct), "peak-to-trough", valueColor = if (result.maxDrawdownPct > 15) LossRed else InkPrimary, modifier = Modifier.weight(1f))
                        StatCard("Sharpe (legacy per-trade)", Fmt.num(result.sharpeApprox), "rough — prefer annualised below", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Sharpe (annualised)", Fmt.num(result.sharpe), "MTM equity · Rf 7%", modifier = Modifier.weight(1f))
                        StatCard("Sortino", Fmt.num(result.sortino), "downside-only risk", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Profit factor", Fmt.num(result.profitFactor), "gross profit / gross loss", modifier = Modifier.weight(1f))
                        StatCard("Expectancy", Fmt.signedInr(result.expectancy), "avg gain per trade", valueColor = pnlColor(result.expectancy), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Gross P&L", Fmt.signedInr(result.grossPnl), "before charges", valueColor = pnlColor(result.grossPnl), modifier = Modifier.weight(1f))
                        StatCard("Charges paid", "−" + Fmt.inr(result.totalCharges), "brokerage · STT · GST · stamp", modifier = Modifier.weight(1f))
                    }
                    if (result.totalTrades >= 5) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatCard("Monte Carlo median", Fmt.signedInr(result.monteCarloMedian), "shuffled-trade outcome", valueColor = pnlColor(result.monteCarloMedian), modifier = Modifier.weight(1f))
                            StatCard("Monte Carlo P5", Fmt.signedInr(result.monteCarloP5), "bad-luck 5th percentile", valueColor = pnlColor(result.monteCarloP5), modifier = Modifier.weight(1f))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard(
                            "Benchmark (buy-hold)",
                            Fmt.pct(result.benchmarkPct),
                            "NIFTY same window",
                            modifier = Modifier.weight(1f),
                            accent = InkSecondary,
                        )
                        StatCard(
                            "Alpha",
                            Fmt.pct(result.alphaPct),
                            "strategy vs benchmark",
                            valueColor = pnlColor(result.alphaPct),
                            modifier = Modifier.weight(1f),
                            accent = if (result.alphaPct >= 0) ProfitGreen else LossRed,
                        )
                    }

                        }
                    }
                }
            }
            item {
                AppCard {
                    Text("Equity curve", color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    EquityCurveChart(result.equityCurve, modifier = Modifier.fillMaxWidth())
                    Text("Capital + cumulative realised P&L per closed trade.", color = InkSecondary, fontSize = 11.sp)
                }
            }
            item {
                AppCard {
                    Text("Candles — ${strategy.symbol}", color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(state.candleSource[strategy.symbol] ?: "Simulated", color = SignalCyan, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    CandleChart(state.candles[strategy.symbol].orEmpty(), modifier = Modifier.fillMaxWidth())
                    Text("Last 60 candles in the desk buffer for this symbol.", color = InkSecondary, fontSize = 11.sp)
                }
            }
            if (coach != null) {
                item {
                    AppCard {
                        Text("AI Coach", color = SignalCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(coach, color = InkSecondary, fontSize = 13.sp)
                    }
                }
            }
            item { SectionTitle("Backtest trades (latest 15)") }
            item {
                AppCard {
                    if (result.trades.isEmpty()) {
                        Text("This backtest produced no trades. Loosen the rule, try a smaller timeframe, or check the AI Coach tips above.", color = InkSecondary, fontSize = 13.sp)
                    } else {
                        result.trades.takeLast(15).reversed().forEachIndexed { idx, t ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${t.symbol} ${t.side} · ${t.qty} qty", color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${Fmt.price(t.entryPrice)} → ${Fmt.price(t.exitPrice)} · ${fmtDateTime(t.exitTime)}",
                                        color = InkSecondary, fontSize = 11.sp, maxLines = 1,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(Fmt.signedInr(t.pnl), color = pnlColor(t.pnl), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Pill(t.reason, InkSecondary)
                                }
                            }
                            if (idx < result.trades.takeLast(15).size - 1) HorizontalDivider(color = DeskOutline.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        } else {
            item {
                AppCard {
                    Text("No backtest yet for this strategy. Run one to see net P&L, win rate, drawdown, the equity curve and AI coaching before deploying.", color = InkSecondary, fontSize = 13.sp)
                }
            }
        }

        item { SectionTitle("Deploy") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { vm.deploy(strategy, TradeMode.PAPER, BrokerId.PAPER); onGoPaper() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ProfitGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Deploy on Paper", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                OutlinedButton(
                    onClick = { showPicker = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    border = BorderStroke(1.dp, GoldAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAmber),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Deploy LIVE via broker…", fontWeight = FontWeight.SemiBold) }
                Text(
                    "Paper needs no keys. Live sends one first order through your broker and then tracks locally — verify fills in your broker app.",
                    color = InkSecondary, fontSize = 11.sp,
                )
                TextButton(onClick = { showDelete = true }, modifier = Modifier.align(Alignment.Start)) {
                    Text("Delete strategy", color = LossRed, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showDelete) {
        ConfirmDialog(
            title = "Delete this strategy?",
            text = "“${strategy.name}” will be removed from your desk. Existing paper trades from it stay in your trade history.",
            confirmLabel = "Delete", danger = true,
            onConfirm = { vm.deleteStrategy(strategy.id); showDelete = false; onDeleted() },
            onDismiss = { showDelete = false },
        )
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            containerColor = DeskSurface2,
            title = { Text("Choose your broker", color = InkPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Live orders are ${if (state.liveOrdersEnabled) "enabled" else "OFF"} (master switch in More → Brokers). Tap a broker to continue.",
                        color = InkSecondary, fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    liveBrokers.forEach { broker ->
                        val configured = state.brokerConfigured[broker.name] == true
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                showPicker = false
                                if (!state.liveOrdersEnabled || !configured) pendingBroker = broker else confirmBroker = broker
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(broker.displayName, color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    when {
                                        !configured -> "Not configured yet"
                                        !state.liveOrdersEnabled -> "Configured · live switch is OFF"
                                        else -> "Ready"
                                    },
                                    color = InkSecondary, fontSize = 11.sp,
                                )
                            }
                            Pill(if (configured) "Configured" else "Not set", if (configured) ProfitGreen else InkSecondary)
                        }
                        HorizontalDivider(color = DeskOutline.copy(alpha = 0.4f))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel", color = InkSecondary) } },
        )
    }

    pendingBroker?.let { broker ->
        val missing = ArrayList<String>()
        if (!state.liveOrdersEnabled) missing.add("the “Enable live orders” master switch is OFF (More → Brokers)")
        if (state.brokerConfigured[broker.name] != true) missing.add("${broker.displayName} keys are not saved yet")
        ConfirmDialog(
            title = "Live trading is not ready",
            text = "Nothing was deployed. Before ${broker.displayName} can take a live order:\n\n• " + missing.joinToString("\n• ") +
                "\n\nHead to Brokers, save your keys (encrypted on device), test the connection, and switch live orders on.",
            confirmLabel = "Go to Brokers",
            onConfirm = { pendingBroker = null; onGoBrokers() },
            onDismiss = { pendingBroker = null },
        )
    }

    confirmBroker?.let { broker ->
        ConfirmDialog(
            title = "Deploy LIVE via ${broker.displayName}?",
            text = "Live mode sends the FIRST order to your broker, then tracks locally on paper logic. You must verify fills, SL/TP and exits in your broker app — nothing is automatic after the first order. Paper-deploy first if you have not tested this strategy.",
            confirmLabel = "Send live order", danger = true,
            onConfirm = { val b = broker; confirmBroker = null; vm.deploy(strategy, TradeMode.LIVE, b); onGoPaper() },
            onDismiss = { confirmBroker = null },
        )
    }
}

// ---------------- Builder ----------------

private data class CondDraft(
    val leftKind: SeriesKind = SeriesKind.EMA,
    val leftPeriod: String = "9",
    val op: Op = Op.CROSSES_ABOVE,
    val rightIsValue: Boolean = false,
    val rightValue: String = "0",
    val rightKind: SeriesKind = SeriesKind.EMA,
    val rightPeriod: String = "21",
)

private fun kindLabel(k: SeriesKind): String = when (k) {
    SeriesKind.CLOSE -> "Close"
    SeriesKind.EMA -> "EMA"
    SeriesKind.SMA -> "SMA"
    SeriesKind.RSI -> "RSI"
    SeriesKind.MACD -> "MACD"
}

private fun kindFromLabel(label: String): SeriesKind = when (label) {
    "Close" -> SeriesKind.CLOSE
    "SMA" -> SeriesKind.SMA
    "RSI" -> SeriesKind.RSI
    "MACD" -> SeriesKind.MACD
    else -> SeriesKind.EMA
}

private fun opLabel(op: Op): String = when (op) {
    Op.GT -> ">"
    Op.LT -> "<"
    Op.GTE -> "≥"
    Op.LTE -> "≤"
    Op.CROSSES_ABOVE -> "crosses above"
    Op.CROSSES_BELOW -> "crosses below"
}

private fun opFromLabel(label: String): Op = when (label) {
    "<" -> Op.LT
    "≥" -> Op.GTE
    "≤" -> Op.LTE
    "crosses above" -> Op.CROSSES_ABOVE
    "crosses below" -> Op.CROSSES_BELOW
    else -> Op.GT
}

private fun defaultPeriod(kind: SeriesKind): Int = when (kind) {
    SeriesKind.EMA -> 9
    SeriesKind.SMA -> 20
    SeriesKind.RSI -> 14
    else -> 0
}

private fun needsPeriod(kind: SeriesKind): Boolean =
    kind == SeriesKind.EMA || kind == SeriesKind.SMA || kind == SeriesKind.RSI

private fun CondDraft.toCondition(): Condition {
    val lp = if (needsPeriod(leftKind)) leftPeriod.toIntOrNull()?.coerceAtLeast(1) ?: defaultPeriod(leftKind) else defaultPeriod(leftKind)
    return if (rightIsValue) {
        Condition(leftKind, lp, op, rightKind = null, rightPeriod = 0, rightValue = rightValue.toDoubleOrNull() ?: 0.0)
    } else {
        val rp = if (needsPeriod(rightKind)) rightPeriod.toIntOrNull()?.coerceAtLeast(1) ?: defaultPeriod(rightKind) else defaultPeriod(rightKind)
        Condition(leftKind, lp, op, rightKind = rightKind, rightPeriod = rp, rightValue = null)
    }
}

private fun Condition.toDraft(): CondDraft = CondDraft(
    leftKind = leftKind,
    leftPeriod = leftPeriod.toString(),
    op = op,
    rightIsValue = rightKind == null,
    rightValue = rightValue?.toString() ?: "0",
    rightKind = rightKind ?: SeriesKind.EMA,
    rightPeriod = if (rightPeriod > 0) rightPeriod.toString() else defaultPeriod(rightKind ?: SeriesKind.EMA).toString(),
)

@Composable
private fun BuilderScreen(
    initial: Strategy?,
    vm: TraderViewModel,
    onCancel: () -> Unit,
    onSaved: (Strategy) -> Unit,
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var symbol by remember(initial?.id) { mutableStateOf(initial?.symbol ?: "NIFTY") }
    var timeframe by remember(initial?.id) { mutableStateOf(initial?.timeframe ?: "5m") }
    var directionLabelText by remember(initial?.id) { mutableStateOf(directionLabel(initial?.direction ?: Direction.LONG_ONLY)) }
    var capital by remember(initial?.id) { mutableStateOf(initial?.capital?.toString() ?: "100000") }
    var qty by remember(initial?.id) { mutableStateOf(initial?.qty?.toString() ?: "25") }
    var slPct by remember(initial?.id) { mutableStateOf(initial?.slPct?.toString() ?: "0.5") }
    var tpPct by remember(initial?.id) { mutableStateOf(initial?.tpPct?.toString() ?: "1.0") }
    var trailingPct by remember(initial?.id) { mutableStateOf(initial?.trailingPct?.toString() ?: "0.3") }
    var combineLabel by remember(initial?.id) {
        mutableStateOf(if ((initial?.rule?.combine ?: Combine.AND) == Combine.AND) "AND — all must match" else "OR — any can match")
    }
    val drafts = remember(initial?.id) {
        mutableStateListOf<CondDraft>().apply {
            val initConds = initial?.rule?.conditions
            if (initConds.isNullOrEmpty()) add(CondDraft()) else initConds.forEach { add(it.toDraft()) }
        }
    }
    var wizardText by remember { mutableStateOf("") }
    var wizardNote by remember { mutableStateOf<String?>(null) }
    var wizardUsed by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val kindOptions = listOf("Close", "EMA", "SMA", "RSI", "MACD")
    val opOptions = listOf(">", "<", "≥", "≤", "crosses above", "crosses below")
    val symbolOptions = SyntheticMarket.symbols.map { it.symbol }
    val tfOptions = listOf("5m", "15m", "30m", "1d")

    fun fillFromDraft(d: Strategy) {
        name = d.name
        symbol = d.symbol
        timeframe = d.timeframe
        directionLabelText = directionLabel(d.direction)
        capital = d.capital.toString()
        qty = d.qty.toString()
        slPct = d.slPct.toString()
        tpPct = d.tpPct.toString()
        trailingPct = d.trailingPct.toString()
        combineLabel = if (d.rule.combine == Combine.AND) "AND — all must match" else "OR — any can match"
        drafts.clear()
        d.rule.conditions.forEach { drafts.add(it.toDraft()) }
        wizardUsed = true
        wizardNote = "Filled from your description (${d.symbol} · ${d.timeframe} · ${directionLabel(d.direction)}). Check every field, tweak anything, then Save."
        saveError = null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel) {
                    Icon(BackIcon, contentDescription = "Back", tint = InkPrimary, modifier = Modifier.size(22.dp))
                }
                Column {
                    Text(if (initial == null) "New strategy" else "Edit strategy", color = InkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Build the rule, save, and we'll backtest it right away.", color = InkSecondary, fontSize = 12.sp)
                }
            }
        }

        item {
            GradientCard(colors = VioletGradientColors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Wizard — describe it in plain English", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("“Buy BANKNIFTY when EMA 9 crosses above EMA 21, SL 0.4%, TP 1.2%”", color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2)
                    }
                    IconChip(PlusIcon, VioletAccent.copy(alpha = 0.35f), sizeDp = 32, iconDp = 16)
                }
            }
            Spacer(Modifier.height(12.dp))
            AppCard {
                LabeledField(
                    value = wizardText, onValueChange = { wizardText = it },
                    label = "Your strategy in words", singleLine = false, minLines = 3,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        if (wizardText.isBlank()) {
                            wizardNote = "Type a sentence first — e.g. “NIFTY EMA 9 crosses above EMA 21, SL 0.5 TP 1”."
                        } else {
                            fillFromDraft(vm.runWizard(wizardText, symbol))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("✦  Generate from AI", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) }
                wizardNote?.let { note ->
                    Spacer(Modifier.height(8.dp))
                    Text(note, color = ProfitGreen, fontSize = 12.sp)
                }
            }
        }

        item {
            AppCard {
                SectionTitle("Basics")
                LabeledField(value = name, onValueChange = { name = it }, label = "Strategy name")
                Spacer(Modifier.height(12.dp))
                Text("SYMBOL", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                ChipSelectRow(options = symbolOptions, selected = symbol, onSelect = { symbol = it })
                Spacer(Modifier.height(12.dp))
                Text("TIMEFRAME", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                ChipSelectRow(options = tfOptions, selected = timeframe.takeIf { it in tfOptions } ?: "5m", onSelect = { timeframe = it })
                Spacer(Modifier.height(12.dp))
                Text("DIRECTION", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                ChipSelectRow(
                    options = listOf("Long only", "Short only", "Long + Short"),
                    selected = directionLabelText,
                    onSelect = { directionLabelText = it },
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(value = capital, onValueChange = { capital = it }, label = "Capital (₹)", keyboardType = KeyboardType.Decimal)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(value = qty, onValueChange = { qty = it }, label = "Qty", keyboardType = KeyboardType.Number)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(value = slPct, onValueChange = { slPct = it }, label = "SL %", keyboardType = KeyboardType.Decimal)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(value = tpPct, onValueChange = { tpPct = it }, label = "TP %", keyboardType = KeyboardType.Decimal)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LabeledField(value = trailingPct, onValueChange = { trailingPct = it }, label = "Trailing stop % (0 = off)", keyboardType = KeyboardType.Decimal)
            }
        }

        item {
            AppCard {
                SectionTitle("Rule")
                Text("COMBINE CONDITIONS WITH", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                ChipSelectRow(
                    options = listOf("AND — all must match", "OR — any can match"),
                    selected = combineLabel,
                    onSelect = { combineLabel = it },
                )
                Spacer(Modifier.height(12.dp))
                drafts.forEachIndexed { index, draft ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DeskSurface,
                        border = BorderStroke(1.dp, DeskOutline.copy(alpha = 0.8f)),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(6.dp).background(SignalCyan, RoundedCornerShape(3.dp)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Condition ${index + 1}", color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                                IconButton(onClick = { if (drafts.size > 1) drafts.removeAt(index) }, modifier = Modifier.size(34.dp)) {
                                    Icon(TrashIcon, contentDescription = "Delete condition", tint = LossRed, modifier = Modifier.size(18.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ChoiceDropdown(
                                        label = "LEFT SIDE",
                                        options = kindOptions,
                                        selected = kindLabel(draft.leftKind),
                                        onSelect = { label ->
                                            val k = kindFromLabel(label)
                                            drafts[index] = draft.copy(
                                                leftKind = k,
                                                leftPeriod = if (needsPeriod(k)) defaultPeriod(k).toString() else draft.leftPeriod,
                                            )
                                        },
                                    )
                                }
                                if (needsPeriod(draft.leftKind)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        LabeledField(
                                            value = draft.leftPeriod,
                                            onValueChange = { drafts[index] = draft.copy(leftPeriod = it) },
                                            label = "Period",
                                            keyboardType = KeyboardType.Number,
                                        )
                                    }
                                } else {
                                    Box(modifier = Modifier.weight(1f).padding(top = 24.dp)) {
                                        Text("No period needed", color = InkSecondary, fontSize = 11.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            ChoiceDropdown(
                                label = "COMPARE",
                                options = opOptions,
                                selected = opLabel(draft.op),
                                onSelect = { drafts[index] = draft.copy(op = opFromLabel(it)) },
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("RIGHT SIDE IS A…", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            ChipSelectRow(
                                options = listOf("Value", "Indicator"),
                                selected = if (draft.rightIsValue) "Value" else "Indicator",
                                onSelect = { drafts[index] = draft.copy(rightIsValue = it == "Value") },
                            )
                            Spacer(Modifier.height(10.dp))
                            if (draft.rightIsValue) {
                                LabeledField(
                                    value = draft.rightValue,
                                    onValueChange = { drafts[index] = draft.copy(rightValue = it) },
                                    label = "Value (e.g. 30 for RSI, 0 for MACD)",
                                    keyboardType = KeyboardType.Decimal,
                                )
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        ChoiceDropdown(
                                            label = "INDICATOR",
                                            options = kindOptions,
                                            selected = kindLabel(draft.rightKind),
                                            onSelect = { label ->
                                                val k = kindFromLabel(label)
                                                drafts[index] = draft.copy(
                                                    rightKind = k,
                                                    rightPeriod = if (needsPeriod(k)) defaultPeriod(k).toString() else draft.rightPeriod,
                                                )
                                            },
                                        )
                                    }
                                    if (needsPeriod(draft.rightKind)) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            LabeledField(
                                                value = draft.rightPeriod,
                                                onValueChange = { drafts[index] = draft.copy(rightPeriod = it) },
                                                label = "Period",
                                                keyboardType = KeyboardType.Number,
                                            )
                                        }
                                    } else {
                                        Box(modifier = Modifier.weight(1f).padding(top = 24.dp)) {
                                            Text("No period needed", color = InkSecondary, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { drafts.add(CondDraft()) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    border = BorderStroke(1.dp, DeskOutline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCyan),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(PlusIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add condition", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item {
            saveError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp), color = LossRed.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, LossRed.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(err, color = InkPrimary, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
                Spacer(Modifier.height(10.dp))
            }
            Button(
                onClick = {
                    val dir = when (directionLabelText) {
                        "Short only" -> Direction.SHORT_ONLY
                        "Long + Short" -> Direction.LONG_SHORT
                        else -> Direction.LONG_ONLY
                    }
                    when {
                        name.isBlank() -> saveError = "Give the strategy a name first."
                        drafts.isEmpty() -> saveError = "Add at least one condition."
                        else -> {
                            val built = Strategy(
                                id = initial?.id ?: UUID.randomUUID().toString(),
                                name = name.trim(),
                                symbol = symbol,
                                timeframe = timeframe,
                                capital = capital.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 100000.0,
                                qty = qty.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                direction = dir,
                                slPct = slPct.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.5,
                                tpPct = tpPct.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 1.0,
                                trailingPct = trailingPct.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                rule = Rule(
                                    combine = if (combineLabel.startsWith("AND")) Combine.AND else Combine.OR,
                                    conditions = drafts.map { it.toCondition() },
                                ),
                                enabled = true,
                                createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                                source = when {
                                    wizardUsed -> "ai"
                                    initial != null -> initial.source
                                    else -> "manual"
                                },
                            )
                            vm.saveStrategy(built)
                            vm.showMessage("Strategy '${built.name}' saved — backtest running.")
                            onSaved(built)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Save strategy", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            Spacer(Modifier.height(8.dp))
            Text("After saving, the desk runs a backtest automatically so you can judge it before deploying.", color = InkSecondary, fontSize = 11.sp)
        }
    }
}
