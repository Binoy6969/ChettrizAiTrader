package com.chettriz.aitrader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chettriz.aitrader.core.BrokerCatalog
import com.chettriz.aitrader.core.BrokerId
import com.chettriz.aitrader.core.DeploymentStatus
import com.chettriz.aitrader.core.SyntheticMarket
import com.chettriz.aitrader.core.TradeMode
import com.chettriz.aitrader.core.Universe

@Composable
fun TraderApp(vm: TraderViewModel) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var builderToken by remember { mutableIntStateOf(0) }

    if (state.userName.isBlank()) {
        WelcomeGate(state, vm)
    } else {
        Scaffold(
            containerColor = DeskBg,
            bottomBar = {
                NavigationBar(containerColor = DeskSurface) {
                    val items = listOf(
                        Triple(HomeIcon, "Home", 0),
                        Triple(ListIcon, "Strategies", 1),
                        Triple(TrendIcon, "Paper", 2),
                        Triple(TrendArrowIcon, "Market", 3),
                        Triple(StarIcon, "Watchlist", 4),
                        Triple(MoreIcon, "More", 5),
                    )
                    items.forEach { (icon, label, index) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(23.dp)) },
                            label = {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    fontWeight = if (tab == index) FontWeight.ExtraBold else FontWeight.Medium,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SignalCyan,
                                selectedTextColor = SignalCyan,
                                indicatorColor = SignalCyan.copy(alpha = 0.14f),
                                unselectedIconColor = InkSecondary,
                                unselectedTextColor = InkSecondary,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                when (tab) {
                    0 -> HomeScreen(
                        state = state, vm = vm,
                        onNewStrategy = { tab = 1; builderToken++ },
                        onWizard = { tab = 1; builderToken++ },
                        onSeePaper = { tab = 2 },
                        onSeeMarket = { tab = 3 },
                        onOpenSettings = { tab = 5 },
                    )
                    1 -> StrategiesScreen(
                        state = state, vm = vm, openBuilderToken = builderToken,
                        onGoBrokers = { tab = 5 },
                        onGoPaper = { tab = 2 },
                    )
                    2 -> PaperScreen(state = state, vm = vm, onGoStrategies = { tab = 1 })
                    3 -> MarketScreen(state = state, vm = vm)
                    4 -> WatchlistScreen(state = state, vm = vm)
                    else -> MoreScreen(state = state, vm = vm)
                }
            }
        }
    }

    state.message?.let { msg ->
        InfoDialog(title = "Chettriz AI Trader", text = msg) { vm.dismissMessage() }
    }
}

@Composable
private fun WelcomeGate(state: UiState, vm: TraderViewModel) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeskBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        GradientCard(colors = HeroGradientColors) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniLogo(sizeDp = 58)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chettriz AI Trader", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Trade ideas on paper first. Go live only with your own broker keys.", color = Color.White, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Namaste! Your paper-first desk is ready when you are.", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(22.dp))
        Text("Welcome to your desk", color = InkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Set a local profile so the desk greets you by name. This is a local demo profile — no server OTP, nothing is verified with a server.",
            color = InkSecondary, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(16.dp))
        AppCard {
            LabeledField(value = name, onValueChange = { name = it }, label = "Your name")
            Spacer(Modifier.height(12.dp))
            LabeledField(value = phone, onValueChange = { phone = it }, label = "Mobile number (optional)", keyboardType = KeyboardType.Phone)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { vm.setUserName(name, phone) },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Enter My Desk", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { vm.setUserName("Guest", phone) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                border = BorderStroke(1.dp, DeskOutline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = InkPrimary),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Continue as Guest", fontWeight = FontWeight.SemiBold) }
        }
        Spacer(Modifier.height(16.dp))
        AppCard {
            Text("On this desk", color = InkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            val perks = listOf(
                SignalCyan to "Paper trading with ₹10,00,000 virtual cash and simulated fills",
                VioletAccent to "Backtests on Yahoo (delayed) or clearly-labelled simulated candles",
                ProfitGreen to "Strategy builder + plain-English AI wizard, all on-device",
                GoldAmber to "Live orders only through your own encrypted broker keys — off by default",
            )
            perks.forEachIndexed { idx, (dot, line) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(22.dp).background(dot, RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(line, color = InkSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                }
                if (idx < perks.size - 1) Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Educational app. Not SEBI-registered investment advice. Live trading involves real risk.",
            color = InkSecondary, fontSize = 11.sp, lineHeight = 16.sp,
        )
    }
}

@Composable
private fun HomeScreen(
    state: UiState,
    vm: TraderViewModel,
    onNewStrategy: () -> Unit,
    onWizard: () -> Unit,
    onSeePaper: () -> Unit,
    onSeeMarket: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val firstName = state.userName.substringBefore(" ").ifBlank { "Trader" }
    val briefSymbols = listOf("NIFTY", "BANKNIFTY", "RELIANCE", "BTCUSD")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniLogo(sizeDp = 48)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chettriz AI Trader", color = InkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Namaste, $firstName · Paper-first desk", color = InkSecondary, fontSize = 12.sp)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = SignalCyan.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable { onOpenSettings() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(SettingsIcon, contentDescription = "Settings", tint = SignalCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Settings",
                            color = SignalCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (state.triggeredAlerts.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.triggeredAlerts.forEach { alert ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GoldAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, GoldAmber.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("⚠", color = GoldAmber, fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Text(alert, color = InkPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = { vm.dismissTriggered(alert) }, modifier = Modifier.size(32.dp)) {
                                    Icon(CloseIcon, contentDescription = "Dismiss alert", tint = InkSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            GradientCard(colors = HeroGradientColors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Market Brief", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Today at a glance · ${state.selectedSymbol}", color = Color.White, fontSize = 12.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Color.White) {
                        Text(
                            state.candleSource[state.selectedSymbol] ?: "Simulated",
                            color = SignalCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                ChipSelectRow(
                    options = briefSymbols,
                    selected = state.selectedSymbol.takeIf { it in briefSymbols } ?: "NIFTY",
                    onSelect = { vm.refreshBrief(it) },
                    onDark = true,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    state.lastBrief.ifBlank { "Pick a symbol and tap Refresh to generate a brief from the latest candles on this device." },
                    color = Color.White, fontSize = 13.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { vm.refreshSymbol(state.selectedSymbol) },
                        enabled = state.selectedSymbol !in state.refreshingSymbols,
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SignalCyan),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (state.selectedSymbol in state.refreshingSymbols) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = SignalCyan, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Refreshing…", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text("Refresh data", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = { vm.refreshBrief(state.selectedSymbol) },
                        modifier = Modifier.weight(1f).height(48.dp),
                        border = BorderStroke(1.dp, Color.White),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Recompute brief", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Spacer(Modifier.height(8.dp))
                Text("${state.dataSource.label} — live data may be delayed. If the refresh fails, simulated candles are used and clearly labelled.", color = Color.White, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Paper cash", Fmt.inr(state.paperCash), "Virtual ₹10L start", modifier = Modifier.weight(1f), accent = SignalCyan)
                    StatCard(
                        "Realised P&L", Fmt.signedInr(state.realizedPnl),
                        "${state.trades.size} closed trades",
                        valueColor = pnlColor(state.realizedPnl), modifier = Modifier.weight(1f),
                        accent = pnlColor(state.realizedPnl),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        "Open positions", state.positions.size.toString(),
                        "Unrealised ${Fmt.signedInr(state.unrealisedTotal())}",
                        valueColor = if (state.positions.isEmpty()) InkPrimary else SignalCyan,
                        modifier = Modifier.weight(1f), accent = VioletAccent,
                    )
                    StatCard(
                        "Running deployments",
                        state.deployments.count { it.status == DeploymentStatus.RUNNING }.toString(),
                        "${state.deployments.count { it.mode == TradeMode.PAPER && it.status == DeploymentStatus.RUNNING }} paper · " +
                            "${state.deployments.count { it.mode == TradeMode.LIVE && it.status == DeploymentStatus.RUNNING }} live-tracking",
                        modifier = Modifier.weight(1f), accent = GoldAmber,
                    )
                }
            }
        }

        item {
            val cs = state.candles[state.selectedSymbol].orEmpty()
            val ltp = state.prices[state.selectedSymbol] ?: cs.lastOrNull()?.close ?: 0.0
            val chg = dayChangePct(cs, ltp)
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${state.selectedSymbol} chart", color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${state.candleSource[state.selectedSymbol] ?: "Simulated"} · ${state.chartTimeframe}",
                            color = InkSecondary, fontSize = 11.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Fmt.price(ltp), color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        Text(Fmt.pct(chg), color = pnlColor(chg), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.height(6.dp))
                val vix = state.indiaVix
                val vixText = if (vix != null && vix.isFinite()) {
                    "India VIX ${Fmt.num(vix, 2)} · ${vixRegime(vix)}"
                } else {
                    "India VIX unavailable — tap to retry"
                }
                val vixColor = when {
                    vix == null || !vix.isFinite() -> InkSecondary
                    vix >= 25.0 -> LossRed
                    vix >= 17.0 -> GoldAmber
                    else -> ProfitGreen
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = vixColor.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, vixColor.copy(alpha = 0.5f)),
                    modifier = Modifier.clickable { vm.refreshVix() },
                ) {
                    Text(
                        vixText,
                        color = vixColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                CandleChart(cs, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSeeMarket,
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Open live chart", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = { vm.refreshSymbol(state.selectedSymbol) },
                        enabled = state.selectedSymbol !in state.refreshingSymbols,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Refresh", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Text(
                    "Tap any strip card below to switch this chart. Prices update live while the app is open.",
                    color = InkSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        item { SectionTitle("Quick actions") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onNewStrategy,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(PlusIcon, contentDescription = "New strategy", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New strategy", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onWizard, modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VioletAccent.copy(alpha = 0.14f),
                            contentColor = VioletAccent,
                        ),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("✦  AI wizard", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = onSeePaper, modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ProfitGreen.copy(alpha = 0.14f),
                            contentColor = ProfitGreen,
                        ),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Paper Desk", fontWeight = FontWeight.Bold) }
                }
                Button(
                    onClick = onSeeMarket, modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalCyan.copy(alpha = 0.14f),
                        contentColor = SignalCyan,
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Market · Heatmap", fontWeight = FontWeight.Bold) }
            }
        }

        item { SectionTitle("Market strip") }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.watchlist) { sym ->
                    val cs = state.candles[sym].orEmpty()
                    val ltp = state.prices[sym] ?: cs.lastOrNull()?.close ?: 0.0
                    val chg = dayChangePct(cs, ltp)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DeskSurface,
                        border = BorderStroke(1.dp, DeskOutline.copy(alpha = 0.6f)),
                        modifier = Modifier.width(172.dp).clickable { vm.selectSymbol(sym) },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InitialChip(sym.take(2), sym, sizeDp = 32, fontSize = 12)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sym, color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                    Text(SyntheticMarket.info(sym).label, color = InkSecondary, fontSize = 10.sp, maxLines = 1)
                                }
                                Text(Fmt.pct(chg), color = pnlColor(chg), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(Fmt.price(ltp), color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text(state.candleSource[sym] ?: "Simulated", color = InkSecondary, fontSize = 9.sp)
                            if (cs.size >= 2) {
                                Sparkline(cs.takeLast(40).map { it.close }, if (chg >= 0) ProfitGreen else LossRed, modifier = Modifier.fillMaxWidth())
                            } else {
                                Text("Loading chart…", color = InkSecondary, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("AI Signals") }
        if (state.signals.isEmpty()) {
            item {
                AppCard {
                    Text("No signals right now. Signals appear here as EMA crosses, RSI extremes and MACD turns show up on your watchlist candles.", color = InkSecondary, fontSize = 13.sp)
                }
            }
        } else {
            item {
                AppCard {
                    state.signals.forEachIndexed { idx, sig ->
                        val col = when (sig.side) {
                            "BUY" -> ProfitGreen
                            "SELL" -> LossRed
                            else -> GoldAmber
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                            Surface(shape = RoundedCornerShape(50), color = col, modifier = Modifier.size(10.dp)) { Spacer(Modifier.size(10.dp)) }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${sig.symbol} · ${sig.title}", color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sig.detail, color = InkSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Pill(sig.side, col)
                        }
                        if (idx < state.signals.size - 1) HorizontalDivider(color = DeskOutline.copy(alpha = 0.4f))
                    }
                }
            }
        }

        item {
            Text(
                "Paper trading is simulated on this device. Briefs and signals are educational summaries of candle data — not financial advice.",
                color = InkSecondary, fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun labelValueRow(label: String, value: String, valueColor: Color = InkPrimary) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = InkSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun PaperScreen(state: UiState, vm: TraderViewModel, onGoStrategies: () -> Unit) {
    var stopTarget by remember { mutableStateOf<String?>(null) }
    var showKillConfirm by remember { mutableStateOf(false) }
    var showSquareOffConfirm by remember { mutableStateOf(false) }
    var showLiveConfirm by remember { mutableStateOf(false) }
    val unrealised = state.unrealisedTotal()
    val liveDeployments = state.deployments.count { it.mode == TradeMode.LIVE }
    val ordersToday = state.trades.count { it.exitTime > System.currentTimeMillis() - 24 * 60 * 60 * 1000 }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialChip("PD", "paper desk", sizeDp = 44, fontSize = 16)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Paper Desk", color = InkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Simulated fills on this device · ₹4 round-trip charges · ticks every ~2.5s", color = InkSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Live deployments: $liveDeployments", color = InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                Text("Orders today: $ordersToday", color = InkSecondary, fontSize = 12.sp)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { showKillConfirm = true },
                    modifier = Modifier.weight(1f).height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LossRed, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                ) { Text("KILL SWITCH — stop all", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1) }
                OutlinedButton(
                    onClick = { showSquareOffConfirm = true },
                    modifier = Modifier.weight(1f).height(46.dp),
                    border = BorderStroke(1.dp, LossRed.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LossRed),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                ) { Text("Square off all positions", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (state.liveOrdersEnabled) "Live orders: ON" else "Live orders: OFF",
                    color = if (state.liveOrdersEnabled) LossRed else InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.liveOrdersEnabled) "First live order goes to your broker — verify fills in the broker app."
                    else "Off: live deploys are blocked until you switch this on in More → Brokers.",
                    color = InkSecondary, fontSize = 11.sp,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.liveOrdersEnabled,
                    onCheckedChange = { on ->
                        if (on) showLiveConfirm = true else vm.setLiveOrdersEnabled(false)
                    },
                )
            }
        }
        item {
            GradientCard(colors = HeroGradientColors) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Paper account", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Simulated ₹10L starting cash — no real money ever leaves this device.", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Cash", Fmt.inr(state.paperCash), "starting ₹10L virtual", modifier = Modifier.weight(1f), accent = SignalCyan)
                    StatCard(
                        "Equity", Fmt.inr(state.paperCash + unrealised),
                        "cash + unrealised", modifier = Modifier.weight(1f), accent = SignalCyan,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        "Realised P&L", Fmt.signedInr(state.realizedPnl),
                        "${state.trades.size} closed trades",
                        valueColor = pnlColor(state.realizedPnl), modifier = Modifier.weight(1f),
                        accent = pnlColor(state.realizedPnl),
                    )
                    StatCard(
                        "Unrealised P&L", Fmt.signedInr(unrealised),
                        "open positions", modifier = Modifier.weight(1f),
                        accent = if (unrealised >= 0) ProfitGreen else LossRed,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Live deployments are tracked locally here too — always verify real fills in your broker app.", color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp, lineHeight = 16.sp)
            }
        }

        item {
            AppCard {
                SectionTitle("Portfolio analytics · tax")
                val xirrVal = state.xirr
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        "XIRR",
                        if (xirrVal != null && xirrVal.isFinite()) Fmt.plainPct(xirrVal) else "—",
                        "annualised, estimated from trades",
                        modifier = Modifier.weight(1f),
                        accent = SignalCyan,
                    )
                    StatCard(
                        "STCG realised",
                        Fmt.signedInr(state.realizedStcg),
                        "holding < 1 year",
                        valueColor = if (state.realizedStcg >= 0) ProfitGreen else LossRed,
                        modifier = Modifier.weight(1f),
                        accent = if (state.realizedStcg >= 0) ProfitGreen else LossRed,
                    )
                    StatCard(
                        "LTCG realised",
                        Fmt.signedInr(state.realizedLtcg),
                        "holding ≥ 1 year",
                        valueColor = if (state.realizedLtcg >= 0) ProfitGreen else LossRed,
                        modifier = Modifier.weight(1f),
                        accent = if (state.realizedLtcg >= 0) ProfitGreen else LossRed,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "STCG/LTCG split uses Xirr.isLongTerm (≥ 365 days) per trade window. Charges are simplified per round trip, so XIRR is slightly optimistic — consult your CA for filing. Sector exposure requires position-sector data not yet tracked.",
                    color = InkSecondary, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
        }


        item { SectionTitle("Deployments") }
        if (state.deployments.isEmpty()) {
            item {
                EmptyState(
                    "No deployments yet. Pick a strategy, run a backtest, then deploy it on paper to watch live ticks manage SL/TP and trailing stops.",
                    "Go to Strategies", onGoStrategies,
                )
            }
        } else {
            items(state.deployments, key = { it.id }) { dep ->
                val pos = state.positions[dep.id]
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(TrendIcon, if (dep.mode == TradeMode.LIVE) GoldAmber else ProfitGreen, sizeDp = 32, iconDp = 16)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dep.strategyName, color = InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${dep.symbol} · ${dep.timeframe} · ${directionLabel(dep.direction)}", color = InkSecondary, fontSize = 11.sp)
                        }
                        if (dep.mode == TradeMode.LIVE) {
                            val brokerName = BrokerId.entries.firstOrNull { it.name == dep.brokerId }?.displayName ?: dep.brokerId
                            Pill("LIVE · $brokerName", GoldAmber)
                        } else {
                            Pill("PAPER", ProfitGreen)
                        }
                    }
                    if (dep.mode == TradeMode.LIVE) {
                        val brokerId = BrokerId.entries.firstOrNull { it.name == dep.brokerId }
                        val masked = brokerId?.let { vm.brokerMasked(it) }
                        if (masked?.isNotEmpty() == true) {
                            val hint = masked.entries.joinToString(" · ") { "${it.key}=${it.value}" }
                            Text("Broker keys (masked): $hint — verify every fill in your broker app.", color = InkSecondary, fontSize = 10.sp, maxLines = 2)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val statusColor = when (dep.status) {
                            DeploymentStatus.RUNNING -> ProfitGreen
                            DeploymentStatus.PAUSED -> GoldAmber
                            DeploymentStatus.STOPPED -> InkSecondary
                            else -> InkSecondary
                        }
                        Pill(dep.status.name, statusColor)
                        Text(
                            "Capital ${Fmt.inr(dep.capital)} · Qty ${dep.qty} · SL ${Fmt.plainPct(dep.slPct)} · TP ${Fmt.plainPct(dep.tpPct)}",
                            color = InkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (dep.note.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(dep.note, color = InkSecondary, fontSize = 11.sp)
                    }
                    if (pos != null) {
                        val ltp = state.prices[pos.symbol] ?: pos.entryPrice
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("In position: ${pos.side} ${pos.qty} qty", color = InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            PnlText(unrealisedPnl(pos, ltp), 13)
                        }
                    }
                    CardDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (dep.status) {
                            DeploymentStatus.RUNNING -> OutlinedButton(
                                onClick = { vm.pauseDeployment(dep.id); vm.showMessage("Deployment paused") }, modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, GoldAmber.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAmber),
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("Pause", fontWeight = FontWeight.Bold) }
                            DeploymentStatus.PAUSED -> Button(
                                onClick = { vm.resumeDeployment(dep.id); vm.showMessage("Deployment resumed") }, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = ProfitGreen, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("Resume", fontWeight = FontWeight.Bold) }
                            DeploymentStatus.STOPPED -> Text("Stopped", color = InkSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                        OutlinedButton(
                            onClick = { vm.exitNow(dep.id); vm.showMessage("Position closed — exit recorded") }, enabled = pos != null, modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = VioletAccent),
                            shape = RoundedCornerShape(10.dp),
                        ) { Text("Exit position", fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = { stopTarget = dep.id },
                            enabled = dep.status != DeploymentStatus.STOPPED, modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, LossRed.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LossRed),
                            shape = RoundedCornerShape(10.dp),
                        ) { Text("Stop", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        item { SectionTitle("Open positions") }
        if (state.positions.isEmpty()) {
            item {
                AppCard {
                    Text("No open positions. When a running deployment's rule fires, the position will appear here with its SL/TP and live unrealised P&L.", color = InkSecondary, fontSize = 13.sp)
                }
            }
        } else {
            items(state.positions.values.toList(), key = { it.id }) { pos ->
                val ltp = state.prices[pos.symbol] ?: pos.entryPrice
                val pnl = unrealisedPnl(pos, ltp)
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(TrendIcon, if (pos.side == "LONG") ProfitGreen else LossRed, sizeDp = 32, iconDp = 16)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${pos.symbol} · ${pos.strategyName}", color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${pos.side} · ${pos.qty} qty · since ${fmtDateTime(pos.entryTime)}", color = InkSecondary, fontSize = 11.sp)
                        }
                        Pill(pos.side, if (pos.side == "LONG") ProfitGreen else LossRed)
                    }
                    Spacer(Modifier.height(8.dp))
                    labelValueRow("Entry → LTP", "${Fmt.price(pos.entryPrice)} → ${Fmt.price(ltp)}")
                    labelValueRow("SL / TP", "${if (pos.slPrice > 0) Fmt.price(pos.slPrice) else "—"} / ${if (pos.tpPrice > 0) Fmt.price(pos.tpPrice) else "—"}")
                    labelValueRow("Best favourable", Fmt.price(if (pos.side == "LONG") pos.highest else pos.lowest))
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text("Unrealised", color = InkSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        PnlText(pnl, 16)
                    }
                }
            }
        }

        item { SectionTitle("Recent trades") }
        if (state.trades.isEmpty()) {
            item {
                AppCard {
                    Text("No closed trades yet. Exits by SL, TP, trailing stop, signal or manual Exit/Stop will land here.", color = InkSecondary, fontSize = 13.sp)
                }
            }
        } else {
            item {
                AppCard {
                    state.trades.take(30).forEachIndexed { idx, t ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${t.strategyName} · ${t.symbol} ${t.side}", color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${Fmt.price(t.entryPrice)} → ${Fmt.price(t.exitPrice)} · ${t.qty} qty · ${fmtDateTime(t.exitTime)}",
                                    color = InkSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                PnlText(t.pnl, 13)
                                Pill(t.reason, InkSecondary)
                            }
                        }
                        if (idx < minOf(29, state.trades.size - 1)) HorizontalDivider(color = DeskOutline.copy(alpha = 0.4f))
                    }
                }
            }
        }
        item {
            Text("Paper fills are simulated for learning. Live mode sends only the first order through your broker; exits still need checking in your broker app.", color = InkSecondary, fontSize = 11.sp)
        }
    }

    stopTarget?.let { id ->
        val dep = state.deployments.firstOrNull { it.id == id }
        ConfirmDialog(
            title = "Stop this deployment?",
            text = "“${dep?.strategyName ?: "Deployment"}” will stop. If a position is open it will be closed at the current price (reason: EXIT) and booked to paper cash.",
            confirmLabel = "Stop deployment", danger = true,
            onConfirm = { vm.stopDeployment(id); stopTarget = null; vm.showMessage("Deployment stopped") },
            onDismiss = { stopTarget = null },
        )
    }
    if (showKillConfirm) {
        val activeCount = state.deployments.count {
            it.status == DeploymentStatus.RUNNING || it.status == DeploymentStatus.PAUSED
        }
        ConfirmDialog(
            title = "KILL SWITCH — stop all deployments?",
            text = if (activeCount == 0) {
                "No active deployments right now. Nothing will be stopped."
            } else {
                "$activeCount active deployment(s) (running or paused) will be stopped. Any open position they hold is closed at the current price (reason: EXIT) and booked to paper cash."
            },
            confirmLabel = "Stop all",
            danger = true,
            onConfirm = { showKillConfirm = false; vm.killSwitch() },
            onDismiss = { showKillConfirm = false },
        )
    }
    if (showLiveConfirm) {
        ConfirmDialog(
            title = "Turn on live orders?",
            text = "Live orders enabled — the first order for a live deployment is sent to your broker through your keys; the rest are tracked locally on this device. Verify fills and exits in your broker app. Only switch this on after a successful Test connection.",
            confirmLabel = "Yes, enable live orders", danger = true,
            onConfirm = { vm.setLiveOrdersEnabled(true); showLiveConfirm = false; vm.showMessage("Live orders enabled") },
            onDismiss = { showLiveConfirm = false },
        )
    }
    if (showSquareOffConfirm) {
        val openCount = state.positions.size
        ConfirmDialog(
            title = "Square off all positions?",
            text = if (openCount == 0) {
                "No open positions right now. Nothing will be exited."
            } else {
                "$openCount open position(s) will be exited at the current price (reason: EXIT) and booked to paper cash. Running deployments stay active and may open new positions on later ticks."
            },
            confirmLabel = "Square off all",
            danger = true,
            onConfirm = { showSquareOffConfirm = false; vm.squareOffAll() },
            onDismiss = { showSquareOffConfirm = false },
        )
    }
}

@Composable
private fun MiniAddChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(6.dp)
            .background(DeskSurface2, RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, DeskOutline), RoundedCornerShape(8.dp)),
    ) {
        Text(
            label,
            color = SignalCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun WatchlistScreen(state: UiState, vm: TraderViewModel) {
    var alertSymbol by remember { mutableStateOf(state.watchlist.firstOrNull() ?: "NIFTY") }
    var alertAbove by remember { mutableStateOf(true) }
    var threshold by remember { mutableStateOf("") }
    var addSearch by remember { mutableStateOf("") }
    val allSymbols = Universe.allSymbols().map { it.symbol }
    val catalog = allSymbols.filter { it !in state.watchlist }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionTitle("My watchlist", "${state.watchlist.size} tracked", null)
        }
        if (state.watchlist.isEmpty()) {
            item {
                GradientCard(colors = listOf(SignalCyan, ProfitGreen)) {
                    Column {
                        IconChip(TrendIcon, Color.White.copy(alpha = 0.2f), sizeDp = 56, iconDp = 28)
                        Spacer(Modifier.height(16.dp))
                        Text("Start building your watchlist", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        Text("Add NSE &amp; BSE stocks below to track live prices and signals.", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 2)
                    }
                }
            }
        } else {
            items(state.watchlist, key = { it }) { sym ->
                val cs = state.candles[sym].orEmpty()
                val ltp = state.prices[sym] ?: cs.lastOrNull()?.close ?: 0.0
                val chg = dayChangePct(cs, ltp)
                val alertCount = state.alerts.count { it.symbol == sym && it.enabled }
                val info = SyntheticMarket.info(sym)
                val source = state.candleSource[sym] ?: "Simulated"
                AppCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left: symbol icon + name
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(
                                icon = TrendIcon,
                                bg = DeskSurface2.copy(alpha = 0.6f),
                                sizeDp = 36,
                                iconDp = 18,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = sym,
                                    color = InkPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "${info.label} · $source",
                                    color = InkSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Right: price + change% stacked
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Fmt.price(ltp),
                                color = InkPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                            Text(
                                text = Fmt.pct(chg),
                                color = pnlColor(chg),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Small sparkline
                        Box(
                            modifier = Modifier.size(56.dp, 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Sparkline(
                                values = cs.takeLast(48).map { it.close },
                                color = if (chg >= 0) ProfitGreen else LossRed,
                                modifier = Modifier.fillMaxSize(),
                                smooth = true,
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Alert badge
                        if (alertCount > 0) {
                            Pill(text = "🔔 $alertCount", color = GoldAmber)
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        // Remove (subtle icon button)
                        IconButton(
                            onClick = {
                                vm.removeFromWatchlist(sym)
                                vm.showMessage("$sym removed from watchlist")
                            },
                        ) {
                            Icon(
                                imageVector = TrashIcon,
                                contentDescription = "Remove $sym",
                                tint = LossRed.copy(alpha = 0.6f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        item { SectionTitle("Add symbols") }
        item {
            AppCard {
                Column {
                    val filteredCatalog = catalog.filter { it.lowercase().contains(addSearch.lowercase()) }
                    val nseResults = filteredCatalog.filter { !it.endsWith(".BO") }
                    val bseResults = filteredCatalog.filter { it.endsWith(".BO") }
                    LabeledField(
                        value = addSearch,
                        onValueChange = { addSearch = it },
                        label = "Search all stocks · NSE + BSE",
                        supportingText = "${filteredCatalog.size} of ${catalog.size} symbols",
                    )
                    Spacer(Modifier.height(14.dp))
                    // Confirm / Add button below search bar
                    Button(
                        onClick = {
                            val typed = addSearch.trim()
                            if (typed.isNotBlank()) {
                                val sym = typed.uppercase()
                                if (sym !in state.watchlist) {
                                    vm.addToWatchlist(sym)
                                    vm.showMessage("$sym added to watchlist")
                                    addSearch = ""
                                } else {
                                    vm.showMessage("$sym already in watchlist")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Add")
                    }
                    Spacer(Modifier.height(14.dp))
                    // Only show catalog results when user has typed something
                    if (addSearch.isNotBlank()) {
                        if (filteredCatalog.isEmpty()) {
                            EmptyState("No matching symbols found.")
                        } else {
                            if (nseResults.isNotEmpty()) {
                                Text("NSE", color = InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                nseResults.chunked(5).forEach { rowSyms ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                                        rowSyms.forEach { sym ->
                                            MiniAddChip(
                                                label = "+ $sym",
                                                onClick = { vm.addToWatchlist(sym); vm.showMessage("$sym added to watchlist") },
                                            )
                                        }
                                    }
                                }
                            }
                            if (bseResults.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text("BSE", color = InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                bseResults.chunked(5).forEach { rowSyms ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                                        rowSyms.forEach { sym ->
                                            MiniAddChip(
                                                label = "+ $sym",
                                                onClick = { vm.addToWatchlist(sym); vm.showMessage("$sym added to watchlist") },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Price alerts") }
        item {
            AppCard {
                ChoiceDropdown(
                    label = "SYMBOL",
                    options = allSymbols,
                    selected = alertSymbol,
                    onSelect = { alertSymbol = it },
                )
                Spacer(Modifier.height(10.dp))
                Text(if (alertAbove) "Alert me when price goes ABOVE" else "Alert me when price goes BELOW", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                ChipSelectRow(options = listOf("Above ↑", "Below ↓"), selected = if (alertAbove) "Above ↑" else "Below ↓", onSelect = { alertAbove = it.startsWith("Above") })
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(value = threshold, onValueChange = { threshold = it }, label = "Threshold price (₹)", keyboardType = KeyboardType.Decimal)
                    }
                    OutlinedButton(
                        onClick = {
                            val ltp = state.prices[alertSymbol] ?: state.candles[alertSymbol]?.lastOrNull()?.close
                            if (ltp != null) threshold = ltp.toString()
                        },
                        border = BorderStroke(1.dp, DeskOutline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCyan),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(52.dp),
                    ) { Text("Use LTP") }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val v = threshold.toDoubleOrNull()
                        if (v != null && v > 0) { vm.addAlert(alertSymbol, alertAbove, v); threshold = ""; vm.showMessage("Price alert set for $alertSymbol") }
                        else if (v != null) vm.showMessage("Enter a price above zero.")
                        else vm.showMessage("Enter a valid threshold price first — or tap “Use LTP”.")
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(BellIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add alert", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Text("Alerts check on live ticks in-app while the app is running — they are not background/server alerts.", color = InkSecondary, fontSize = 11.sp)
            }
        }
        if (state.alerts.isEmpty()) {
            item {
                AppCard { Text("No price alerts yet. Create one above — for example, NIFTY above its current price.", color = InkSecondary, fontSize = 13.sp) }
            }
        } else {
            items(state.alerts, key = { it.id }) { alert ->
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(alert.symbol, color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${if (alert.above) "Above" else "Below"} ${Fmt.price(alert.threshold)} · created ${fmtDate(alert.createdAt)}",
                                color = InkSecondary, fontSize = 12.sp,
                            )
                        }
                        Switch(
                            checked = alert.enabled,
                            onCheckedChange = { vm.toggleAlert(alert.id, it); vm.showMessage("Alert ${if (it) "enabled" else "disabled"}") },
                        )
                        IconButton(onClick = { vm.deleteAlert(alert.id); vm.showMessage("Alert deleted") }) {
                            Icon(TrashIcon, contentDescription = "Delete alert", tint = InkSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreScreen(state: UiState, vm: TraderViewModel) {
    var profName by remember(state.userName) { mutableStateOf(state.userName) }
    var profPhone by remember(state.userPhone) { mutableStateOf(state.userPhone) }
    var selectedBroker by remember { mutableStateOf(BrokerId.ZERODHA) }
    var showLiveConfirm by remember { mutableStateOf(false) }
    var chatText by remember { mutableStateOf("") }
    var ceoChatText by remember { mutableStateOf("") }
    var fieldValues by remember(selectedBroker) { mutableStateOf(vm.brokerValues(selectedBroker)) }
    val chatScroll = rememberScrollState()
    val ceoScroll = rememberScrollState()
    LaunchedEffect(state.chatMessages.size) {
        chatScroll.animateScrollTo(chatScroll.maxValue)
    }
    LaunchedEffect(state.ceoMessages.size) {
        ceoScroll.animateScrollTo(ceoScroll.maxValue)
    }
    val def = BrokerCatalog.def(selectedBroker)
    val isConfigured = state.brokerConfigured[selectedBroker.name] == true || selectedBroker == BrokerId.PAPER

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialChip("CM", "chettriz", sizeDp = 44, fontSize = 16)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("More", color = InkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Profile, brokers, AI assistant and about — everything else on your desk.", color = InkSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            GradientCard(colors = listOf(Color(0xFF0E7490), Color(0xFF047857))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Profile", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Local demo profile — no server OTP. Stored only on this device.", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                LabeledField(value = profName, onValueChange = { profName = it }, label = "Name")
                Spacer(Modifier.height(10.dp))
                LabeledField(value = profPhone, onValueChange = { profPhone = it }, label = "Mobile", keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { if (profName.isNotBlank()) vm.setUserName(profName, profPhone) else vm.showMessage("Enter a name to save your profile.") },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Save profile", fontWeight = FontWeight.Bold) }
            }
        }

        item {
            GradientCard(colors = listOf(Color(0xFF0E7490), Color(0xFF047857))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Brokers & live trading", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Bring your own keys, AES-256-GCM encrypted in Android Keystore on this device.", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconChip(BellIcon, SignalCyan.copy(alpha = 0.22f), sizeDp = 30, iconDp = 16)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable live orders", color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (state.liveOrdersEnabled) "ON — live deploys may send a real first order via your broker keys."
                            else "OFF (default) — live deploys are blocked until you switch this on and confirm.",
                            color = if (state.liveOrdersEnabled) GoldAmber else InkSecondary, fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = state.liveOrdersEnabled,
                        onCheckedChange = { on ->
                            if (on) showLiveConfirm = true else vm.setLiveOrdersEnabled(false)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                BrokerCatalog.defs.forEach { brokerDef ->
                    val configured = state.brokerConfigured[brokerDef.id.name] == true || brokerDef.id == BrokerId.PAPER
                    val isSel = brokerDef.id == selectedBroker
                    AppCard(modifier = Modifier.padding(bottom = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedBroker = brokerDef.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    brokerDef.id.displayName,
                                    color = if (isSel) SignalCyan else InkPrimary,
                                    fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                                )
                                Text(brokerDef.summary, color = InkSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Pill(if (brokerDef.id == BrokerId.PAPER) "Built-in" else if (configured) "Configured" else "Not set", if (configured) ProfitGreen else InkSecondary)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(def.id.displayName, color = InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(def.summary, color = InkSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                if (def.fields.isEmpty()) {
                    Text("No credentials needed — the built-in paper engine simulates fills on this device.", color = InkSecondary, fontSize = 13.sp)
                } else {
                    val masked = remember(selectedBroker, state.brokerConfigured) { vm.brokerMasked(selectedBroker) }
                    if (masked.isNotEmpty()) {
                        Text("Saved on device: " + masked.entries.joinToString(" · ") { "${it.key} = ${it.value}" }, color = ProfitGreen, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    def.fields.forEach { field ->
                        LabeledField(
                            value = fieldValues[field.key] ?: "",
                            onValueChange = { fieldValues = fieldValues + (field.key to it) },
                            label = field.label + if (field.required) "" else " (optional)",
                            supportingText = field.hint,
                            secret = field.secret,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.saveBroker(selectedBroker, fieldValues.filterValues { it.isNotBlank() }) },
                            colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) { Text("Save keys securely", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = { vm.testBroker(selectedBroker) },
                            border = BorderStroke(1.dp, DeskOutline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = InkPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) { Text("Test connection", fontSize = 13.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            vm.wipeBroker(selectedBroker)
                            fieldValues = def.fields.associate { it.key to "" }
                        },
                        border = BorderStroke(1.dp, LossRed.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LossRed),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("Wipe saved keys") }
                }
                state.brokerTestResults[selectedBroker.name]?.let { result ->
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (result.startsWith("✓")) ProfitGreen else if (result.startsWith("Testing")) SignalCyan else LossRed).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, (if (result.startsWith("✓")) ProfitGreen else if (result.startsWith("Testing")) SignalCyan else LossRed).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(result, color = InkPrimary, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(def.docsNote, color = InkSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                val brokerNote = when (def.id) {
                    BrokerId.GROWW -> "No general public retail trading API yet — testConnection and placeOrder always fail honestly. Use Paper or Webhook for Groww strategies."
                    BrokerId.DHAN, BrokerId.FYERS -> "Orders need an instrument/security-id mapping for ${def.id.displayName} — the core client returns a pre-network honest failure instead of faking success. Configure the mapping or use Webhook."
                    BrokerId.ZERODHA, BrokerId.UPSTOX, BrokerId.ANGEL_ONE -> "Connect subscription may be required for live data and order placement. Access tokens typically expire daily — re-test after each login."
                    else -> "No special limits."
                }
                Text("Honest limit: $brokerNote", color = InkSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }

        item {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(VioletAccent, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MoreIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Assistant", color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("On-device helper — briefs, backtest coaching, sizing and broker answers.", color = InkSecondary, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Try a quick question:", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Give me today's market brief", "Explain my last backtest", "How do I deploy live?")
                        .forEach { chip ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = { vm.sendChat(chip) }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Pill(chip, VioletAccent)
                            }
                        }
                }
                Spacer(Modifier.height(14.dp))
                if (state.chatMessages.isEmpty()) {
                    Text("No messages yet. Ask for a “NIFTY brief”, describe a strategy in plain English, or ask about position sizing and brokers.", color = InkSecondary, fontSize = 13.sp)
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 340.dp)
                            .verticalScroll(chatScroll)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.chatMessages.forEach { (isUser, text) ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 14.dp, topEnd = 14.dp,
                                        bottomStart = if (isUser) 14.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 14.dp,
                                    ),
                                    color = if (isUser) VioletAccent.copy(alpha = 0.16f) else DeskSurface2,
                                    border = BorderStroke(1.dp, if (isUser) VioletAccent.copy(alpha = 0.5f) else DeskOutline.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth(0.85f),
                                ) {
                                    Text(text, color = InkPrimary, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        LabeledField(
                            value = chatText, onValueChange = { chatText = it },
                            label = "Ask the assistant…", singleLine = true,
                        )
                    }
                    Button(
                        onClick = { vm.sendChat(chatText); chatText = "" },
                        enabled = chatText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(52.dp),
                    ) {
                        Icon(SendIcon, contentDescription = "Send", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("The assistant runs rules on this device — no chat server. Market views are educational summaries, not financial advice.", color = InkSecondary, fontSize = 11.sp)
            }
        }

        item { LlmSettingsCard(state = state, vm = vm) }

        // ---------------- CEO Agent card ----------------

        item {
            AppCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(SignalCyan, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("CH", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("CEO Agent", color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Executive view — portfolio health, risk, daily briefing.", color = InkSecondary, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    val ceo = vm.ceoHealth()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatChip(label = "Health", value = ceo.score.toString() + "/100", color = SignalCyan)
                        StatChip(label = "Tier", value = ceo.tier, color = ProfitGreen)
                        StatChip(label = "Risk", value = ceo.riskLevel, color = if (ceo.riskLevel == "Low") ProfitGreen else GoldAmber)
                        StatChip(label = "P&L", value = fmtInr(ceo.totalPnl), color = if (ceo.totalPnl >= 0) ProfitGreen else LossRed)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(ceo.summary, color = InkPrimary, fontSize = 13.sp)
                    Text(ceo.recommendation, color = InkSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Portfolio health", "Daily briefing", "Risk assessment", "Deployments")
                            .forEach { chip ->
                                Row(
                                    modifier = Modifier.weight(1f).clickable(onClick = { vm.sendCeoChat(chip) }),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Pill(chip, SignalCyan.copy(alpha = 0.18f), textColor = SignalCyan)
                                }
                            }
                    }
                    Spacer(Modifier.height(12.dp))

                    if (state.ceoMessages.isEmpty()) {
                        Text("No CEO messages yet. Ask about portfolio health, risk, daily briefing, or deployments.", color = InkSecondary, fontSize = 13.sp)
                    } else {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 260.dp)
                                .verticalScroll(ceoScroll)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.ceoMessages.forEach { (isUser, text) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                                    Surface(
                                        shape = RoundedCornerShape(
                                            topStart = 14.dp, topEnd = 14.dp,
                                            bottomStart = if (isUser) 14.dp else 4.dp,
                                            bottomEnd = if (isUser) 4.dp else 14.dp,
                                        ),
                                        color = if (isUser) SignalCyan.copy(alpha = 0.16f) else DeskSurface2,
                                        border = BorderStroke(1.dp, if (isUser) SignalCyan.copy(alpha = 0.5f) else DeskOutline.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth(0.85f),
                                    ) {
                                        Text(text, color = InkPrimary, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledField(
                                value = ceoChatText, onValueChange = { ceoChatText = it },
                                label = "Ask the CEO…", singleLine = true,
                            )
                        }
                        Button(
                            onClick = { vm.sendCeoChat(ceoChatText); ceoChatText = "" },
                            enabled = ceoChatText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(52.dp),
                        ) {
                            Icon(SendIcon, contentDescription = "Send", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                GradientCard(colors = HeroGradientColors, modifier = Modifier.height(92.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MiniLogo(sizeDp = 48)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Chettriz AI Trader", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Paper-first trading desk · Version 1.0", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Chettriz AI Trader is a paper-first educational app for learning rule-based trading. It is not SEBI-registered investment advice, and nothing here is a recommendation to buy or sell.",
                    color = InkSecondary, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Live trading happens only through your own broker API keys, entered by you and encrypted on this device. Data is labelled live-delayed (Yahoo) or simulated — simulated candles are deterministic practice data, not real market history.",
                    color = InkSecondary, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Capital at risk note: backtests and paper results do not guarantee live outcomes. Charges shown are simplified (₹2 per side in backtests). Start on paper, size small, and verify every live fill in your broker app.",
                    color = InkSecondary, fontSize = 12.sp,
                )
            }
        }
    }

    if (showLiveConfirm) {
        ConfirmDialog(
            title = "Turn on live orders?",
            text = "Live orders can place real orders with YOUR broker keys. The first order for a live deployment is sent by this app, and local paper-tracking continues on this device — you must verify fills and exits in your broker app.\n\nOnly switch this on if you understand the risks and have tested the broker connection successfully.",
            confirmLabel = "Yes, enable live orders", danger = true,
            onConfirm = { vm.setLiveOrdersEnabled(true); showLiveConfirm = false },
            onDismiss = { showLiveConfirm = false },
        )
    }
}
