package com.chettriz.aitrader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chettriz.aitrader.core.DataSource
import com.chettriz.aitrader.core.LlmCatalog
import com.chettriz.aitrader.core.LlmMode
import com.chettriz.aitrader.core.OptionsMath
import com.chettriz.aitrader.core.RiskCalc
import com.chettriz.aitrader.core.ScanPreset
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

@Composable
private fun SmallChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp).padding(end = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) SignalCyan else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) Color.White else InkPrimary,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        shape = AppShapes.chip,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun MarketScreen(state: UiState, vm: TraderViewModel) {
    val selected = state.selectedSymbol
    val candles = state.candles[selected].orEmpty()
    LaunchedEffect(Unit) { vm.refreshHeatmap() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle("Live Market · Chart & Heatmap")
        Text(
            state.candleSource[selected] ?: "Simulated (offline demo data)",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary,
        )

        Text("Data source — pick a site", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            DataSource.entries.forEach { ds ->
                SmallChip(ds.label, state.dataSource == ds) { vm.setDataSource(ds) }
            }
        }
        if (state.dataSource.needsKey) {
            Text(
                "Alpha Vantage needs a free API key — add it in More → AI Settings.",
                style = MaterialTheme.typography.bodySmall, color = GoldAmber,
            )
        }

        Text("Timeframe", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("1m", "5m", "15m", "30m", "60m", "1d").forEach { tf ->
                SmallChip(tf, state.chartTimeframe == tf) { vm.setChartTimeframe(tf) }
            }
        }

        Text("Symbol", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            (listOf(selected) + state.watchlist).distinct().take(12).forEach { sym ->
                SmallChip(sym, sym == selected) {
                    vm.selectSymbol(sym)
                    vm.refreshSymbol(sym)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$selected · ${state.chartTimeframe}",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { vm.refreshSymbol(selected) }, modifier = Modifier.height(48.dp)) { Text("Refresh", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Spacer(Modifier.height(8.dp))
                if (candles.isEmpty()) {
                    Text("No candle data yet — tap Refresh.", color = InkSecondary)
                } else {
                    CandleChart(candles, Modifier.fillMaxWidth().height(250.dp))
                }
            }
        }

    // ---------------- Bar-replay lite ----------------
    val replayAll = candles
    var replayIndex by remember { mutableIntStateOf(-1) }
    var replayPlaying by remember { mutableStateOf(false) }
    val replayMax = replayAll.size - 1
    LaunchedEffect(replayPlaying) {
        if (replayPlaying) {
            while (replayPlaying && replayIndex.compareTo(replayMax) < 0) {
                delay(350)
                if (replayPlaying) replayIndex++
            }
            if (replayIndex.compareTo(replayMax) >= 0) replayPlaying = false
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bar replay — $selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { replayIndex = -1; replayPlaying = false },
                    enabled = replayIndex != -1,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp),
                ) { Text("Live", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                Button(
                    onClick = { replayPlaying = !replayPlaying; if (!replayPlaying && replayIndex == -1) replayIndex = 0 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (replayPlaying) LossRed else VioletAccent,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(if (replayPlaying) "Pause" else "Play", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Slider(
                value = if (replayIndex == -1) replayMax.coerceAtLeast(0).toFloat() else replayIndex.toFloat(),
                onValueChange = { replayPlaying = false; replayIndex = it.toInt().coerceIn(0, replayMax.coerceAtLeast(0)) },
                valueRange = 0f..replayMax.coerceAtLeast(0).toFloat(),
            )
            val showCandles = if (replayIndex == -1) replayAll else replayAll.take(replayIndex + 1)
            CandleChart(showCandles, Modifier.fillMaxWidth().height(160.dp))
        }
    }

    // ---------------- Scanner results card ----------------

        SectionTitle("Scanner — education-only") { vm.runScanner() }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            ScanPreset.entries.forEach { preset ->
                SmallChip(preset.label, state.scanPreset == preset) {
                    vm.setScanPreset(preset)
                }
            }
        }
        Button(
            onClick = { vm.runScanner() },
            enabled = !state.scanning,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (state.scanning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Scanning…", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text("Scan watchlist", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (state.scanning) {
            SkeletonRow(lines = 4, modifier = Modifier.fillMaxWidth())
        } else if (state.scanResults.isEmpty()) {
            EmptyState("No scan results yet. Tap “Scan watchlist” to run the preset scanner.", icon = TrendIcon)
        } else {
            state.scanResults.forEach { hit ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.symbol, color = InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(hit.detail, color = InkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Fmt.price(hit.price), color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
                                Text(Fmt.pct(hit.changePct), color = pnlColor(hit.changePct), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { vm.selectSymbol(hit.symbol); vm.refreshSymbol(hit.symbol) },
                                modifier = Modifier.weight(1f).height(44.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SignalCyan.copy(alpha = 0.14f), contentColor = SignalCyan),
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("Open chart", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            OutlinedButton(
                                onClick = { vm.selectSymbol(hit.symbol); vm.refreshSymbol(hit.symbol) },
                                modifier = Modifier.weight(1f).height(44.dp),
                                border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCyan),
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("Refresh", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
        Text("Education-only scan · not advice — results are pattern matches on daily candles, not buy/sell recommendations.", color = InkSecondary, fontSize = 11.sp, lineHeight = 16.sp)

        Text("Search all stocks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "NSE + BSE universe · typing any symbol auto-tries .NS / .BO",
            color = InkSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(6.dp))
        LabeledField(
            value = state.stockQuery,
            onValueChange = { vm.searchAllStocks(it) },
            label = "Type symbol or company name — e.g. RELIANCE, TCS, INFY.BO",
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.stockQuery.isNotBlank()) {
            if (state.stockResults.isEmpty()) {
                EmptyState("No match for \"${state.stockQuery}\". Try a symbol like RELIANCE, TCS, SBIN or a BSE ticker like RELIANCE.BO.")
            } else {
                Text(
                    "${state.stockResults.size} match${if (state.stockResults.size == 1) "" else "es"} · showing up to 50",
                    color = InkSecondary,
                    fontSize = 11.sp,
                )
                state.stockResults.take(50).forEach { info ->
                    val isBse = info.symbol.endsWith(".BO") || info.yahoo.endsWith(".BO")
                    val price = state.prices[info.symbol] ?: info.basePrice
                    val cs = state.candles[info.symbol]
                    val chg = if (cs != null && cs.size >= 2 && cs[cs.size - 2].close != 0.0) {
                        (cs.last().close - cs[cs.size - 2].close) / cs[cs.size - 2].close * 100.0
                    } else {
                        0.0
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        info.symbol,
                                        fontWeight = FontWeight.Bold,
                                        color = InkPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val tagColor = if (isBse) GoldAmber else SignalCyan
                                    Box(
                                        modifier = Modifier
                                            .clip(AppShapes.chip)
                                            .background(tagColor.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            if (isBse) "BSE" else "NSE",
                                            color = tagColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                if (info.label.isNotBlank() && !info.label.equals(info.symbol, ignoreCase = true)) {
                                    Text(
                                        "· ${info.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Fmt.price(price),
                                    color = InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                                Text(
                                    Fmt.pct(chg),
                                    color = pnlColor(chg),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = { vm.openStock(info.symbol) }) {
                                Text("Open + Watch", fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Heatmap — today %", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { vm.refreshHeatmap() }, enabled = !state.loadingHeatmap) {
                Text(if (state.loadingHeatmap) "Loading…" else "Refresh heatmap")
            }
        }
        if (state.heatmap.isEmpty()) {
            Text(
                if (state.loadingHeatmap) "Fetching index + stock moves…" else "No heatmap data yet — tap Refresh heatmap.",
                color = InkSecondary,
            )
        } else {
            state.heatmap.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { item ->
                        val up = item.changePct >= 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(88.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(if (up) ProfitGreen else LossRed)
                                .clickable {
                                    vm.selectSymbol(item.symbol)
                                    vm.refreshSymbol(item.symbol)
                                }
                                .padding(8.dp),
                        ) {
                            Column {
                                Text(
                                    item.symbol,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    String.format(Locale.ENGLISH, "%+.2f%%", item.changePct),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    fmtInr(item.price),
                                    color = Color.White.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap any tile to open its chart. Green = up today, red = down. Levels only — not advice.",
                style = MaterialTheme.typography.bodySmall, color = InkSecondary,
            )
        }

        SectionTitle("Calculators — Position Size & Options Greeks")
        CalculatorsCard(state, vm)

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun LlmSettingsCard(state: UiState, vm: TraderViewModel) {
    var mode by remember { mutableStateOf(state.llmMode) }
    var providerId by remember { mutableStateOf(state.llmProvider) }
    var model by remember { mutableStateOf(state.llmModel) }
    var baseUrl by remember { mutableStateOf(state.llmBaseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var marketKey by remember { mutableStateOf("") }
    val def = LlmCatalog.def(providerId)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("AI Settings — Online / Offline", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Offline = built-in on-device brain (works free, no network). " +
                    "Online = your own LLM API key sends chat to the provider you pick. " +
                    "Auto tries online first, then falls back offline. Keys stay encrypted on this device.",
                style = MaterialTheme.typography.bodySmall, color = InkSecondary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(
                    when {
                        state.llmMode == LlmMode.OFFLINE -> "Offline brain"
                        state.llmConfigured -> "Online ready ✓"
                        else -> "Online needs key"
                    },
                    if (state.llmMode != LlmMode.OFFLINE && state.llmConfigured) ProfitGreen else GoldAmber,
                )
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(
                    when {
                        state.llmConfigured && state.llmKeyHint.isNotBlank() -> "API key saved ••••${state.llmKeyHint} (masked)"
                        state.llmConfigured -> "API key saved (masked)"
                        else -> "No API key saved"
                    },
                    style = MaterialTheme.typography.bodySmall, color = InkSecondary,
                )
            }

            Text("Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                LlmMode.entries.forEach { m ->
                    SmallChip(m.label, mode == m) { mode = m }
                }
            }

            Text("Provider", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                LlmCatalog.providers.forEach { p ->
                    SmallChip(p.label, providerId == p.id) {
                        providerId = p.id
                        if (model.isBlank()) model = p.defaultModel
                        if (baseUrl.isBlank()) baseUrl = p.baseUrl
                    }
                }
            }
            Text(def.hint, style = MaterialTheme.typography.bodySmall, color = InkSecondary)

            LabeledField(
                value = model,
                onValueChange = { model = it },
                label = "Model (blank = ${def.defaultModel})",
                modifier = Modifier.fillMaxWidth(),
            )
            if (!def.gemini) {
                LabeledField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = "Base URL (blank = ${def.baseUrl})",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LabeledField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = if (state.llmConfigured && state.llmKeyHint.isNotBlank())
                    "LLM API key — saved ••••${state.llmKeyHint} · paste to replace (blank = keep)"
                else "LLM API key (blank = keep saved key)",
                modifier = Modifier.fillMaxWidth(),
                secret = true,
            )
            LabeledField(
                value = marketKey,
                onValueChange = { marketKey = it },
                label = "Alpha Vantage key — only for that data source (blank = keep saved)",
                modifier = Modifier.fillMaxWidth(),
                secret = true,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.saveLlmSettings(mode, providerId, model, baseUrl, apiKey, marketKey)
                    apiKey = ""
                    marketKey = ""
                }) { Text("Save AI settings") }
                OutlinedButton(onClick = {
                    vm.testLlm(providerId, mode, model, baseUrl, apiKey, marketKey)
                }) { Text("Test connection") }
                OutlinedButton(onClick = { vm.wipeLlmKey() }) { Text("Wipe keys") }
            }
            if (state.llmTestResult.isNotBlank()) {
                Text(state.llmTestResult, style = MaterialTheme.typography.bodySmall, color = InkSecondary)
            }
        }
    }
}

@Composable
private fun CalcRow(label: String, value: String, valueColor: Color = InkPrimary) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun CalculatorsCard(state: UiState, vm: TraderViewModel) {
    val selected = state.selectedSymbol
    val lastPrice = state.prices[selected] ?: state.candles[selected]?.lastOrNull()?.close
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Position size — risk-based", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            PositionSizeCalculator(selected, lastPrice)
            HorizontalDivider(color = DeskOutline.copy(alpha = 0.6f))
            Text("Options Greeks — Black-Scholes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            OptionsCalculator(selected, lastPrice)
            Text(
                "Arithmetic helpers for learning only — no live option quotes, no volatility skew, no dividends. Not advice.",
                style = MaterialTheme.typography.bodySmall, color = InkSecondary,
            )
        }
    }
}

@Composable
private fun PositionSizeCalculator(symbol: String, lastPrice: Double?) {
    val fmtPlain: (Double) -> String = { String.format(Locale.ENGLISH, "%.2f", it) }
    var capital by remember { mutableStateOf("100000") }
    var riskPct by remember { mutableStateOf("1") }
    var entry by remember(symbol) { mutableStateOf(lastPrice?.let { fmtPlain(it) } ?: "") }
    var stopLoss by remember { mutableStateOf("") }
    var lotChoice by remember { mutableStateOf("None") }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            value = capital, onValueChange = { capital = it }, label = "Capital (₹)",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
        LabeledField(
            value = riskPct, onValueChange = { riskPct = it }, label = "Risk per trade (%)",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            value = entry, onValueChange = { entry = it }, label = "Entry price",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
        LabeledField(
            value = stopLoss, onValueChange = { stopLoss = it }, label = "Stop-loss price",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
    }
    if (lastPrice != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$symbol last price: ${Fmt.price(lastPrice)}",
                style = MaterialTheme.typography.bodySmall, color = InkSecondary, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { entry = fmtPlain(lastPrice) }) { Text("Use as entry") }
        }
    }

    val cap = capital.toDoubleOrNull()
    val rp = riskPct.toDoubleOrNull()
    val en = entry.toDoubleOrNull()
    val sl = stopLoss.toDoubleOrNull()
    if (cap == null || rp == null || en == null || sl == null ||
        cap <= 0.0 || rp <= 0.0 || en <= 0.0 || sl <= 0.0
    ) {
        Text(
            "Enter valid positive numbers for capital, risk %, entry and stop-loss.",
            style = MaterialTheme.typography.bodySmall, color = InkSecondary,
        )
    } else if (en == sl) {
        Text(
            "Stop-loss equals entry — no risk per unit. Move the stop above or below entry.",
            style = MaterialTheme.typography.bodySmall, color = GoldAmber,
        )
    } else {
        val size = remember(cap, rp, en, sl) { RiskCalc.positionSize(cap, rp / 100.0, en, sl) }
        CalcRow("Quantity to buy", "${Fmt.qty(size.qty)} units")
        CalcRow("Risk budget", Fmt.inr(size.riskInr))
        CalcRow("Capital used", Fmt.inr(size.capitalUsedInr), if (size.capitalUsedInr > cap) LossRed else InkPrimary)
        if (size.capitalUsedInr > cap) {
            Text(
                "Capital used exceeds your capital — reduce size or use margin; this sizing does not check margin.",
                style = MaterialTheme.typography.bodySmall, color = GoldAmber,
            )
        }
        if (size.qty == 0) {
            Text(
                "Risk budget is smaller than the per-unit risk (|entry − stop|), so 0 units fit.",
                style = MaterialTheme.typography.bodySmall, color = GoldAmber,
            )
        }

        Text("Futures lot check (optional)", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
        val lots = listOf("None" to 0, "NIFTY" to 65, "BANKNIFTY" to 30, "FINNIFTY" to 60, "MIDCPNIFTY" to 120)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            lots.forEach { (name, lot) ->
                SmallChip(if (lot == 0) name else "$name $lot", lotChoice == name) { lotChoice = name }
            }
        }
        val lotSize = lots.firstOrNull { it.first == lotChoice }?.second ?: 0
        if (lotSize > 0) {
            val oneLot = RiskCalc.oneLotRiskInr(abs(en - sl), lotSize)
            if (oneLot > size.riskInr) {
                Text(
                    "1 lot risks ${Fmt.inr(oneLot)} — more than your ${Fmt.inr(size.riskInr)} risk budget. Reduce size or skip.",
                    style = MaterialTheme.typography.bodySmall, color = GoldAmber, fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    "1 $lotChoice lot ($lotSize) risks ${Fmt.inr(oneLot)} — within your ${Fmt.inr(size.riskInr)} risk budget.",
                    style = MaterialTheme.typography.bodySmall, color = InkSecondary,
                )
            }
        }
    }
}

@Composable
private fun OptionsCalculator(symbol: String, lastPrice: Double?) {
    val fmtPlain: (Double) -> String = { String.format(Locale.ENGLISH, "%.2f", it) }
    var spot by remember(symbol) { mutableStateOf(lastPrice?.let { fmtPlain(it) } ?: "") }
    var strike by remember(symbol) { mutableStateOf("") }
    var days by remember { mutableStateOf("7") }
    var ivPct by remember { mutableStateOf("15") }
    var ratePct by remember { mutableStateOf("7") }
    var isCall by remember { mutableStateOf(true) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            value = spot, onValueChange = { spot = it }, label = "Spot",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
        LabeledField(
            value = strike, onValueChange = { strike = it }, label = "Strike",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            value = days, onValueChange = { days = it }, label = "Days to expiry",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
        LabeledField(
            value = ivPct, onValueChange = { ivPct = it }, label = "IV %",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(
            value = ratePct, onValueChange = { ratePct = it }, label = "Risk-free rate %",
            modifier = Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = Modifier.weight(1f)) {
            SmallChip("Call", isCall) { isCall = true }
            SmallChip("Put", !isCall) { isCall = false }
        }
        if (lastPrice != null) {
            TextButton(onClick = {
                val p = fmtPlain(lastPrice)
                spot = p
                strike = p
            }) { Text("ATM from LTP") }
        }
    }

    val s = spot.toDoubleOrNull()
    val k = strike.toDoubleOrNull()
    val d = days.toDoubleOrNull()
    val iv = ivPct.toDoubleOrNull()
    val r = ratePct.toDoubleOrNull()
    if (s == null || k == null || d == null || iv == null || r == null ||
        !s.isFinite() || !k.isFinite() || !d.isFinite() || !iv.isFinite() || !r.isFinite() ||
        s <= 0.0 || k <= 0.0 || d < 0.0 || iv < 0.0
    ) {
        Text(
            "Enter valid numbers: spot & strike > 0, days ≥ 0, IV ≥ 0, rate in % (e.g. 7).",
            style = MaterialTheme.typography.bodySmall, color = InkSecondary,
        )
    } else {
        val years = d / 365.0
        val vol = iv / 100.0
        val rate = r / 100.0
        val premium = remember(s, k, years, rate, vol, isCall) { OptionsMath.price(s, k, years, rate, vol, isCall) }
        val greeks = remember(s, k, years, rate, vol, isCall) { OptionsMath.greeks(s, k, years, rate, vol, isCall) }
        val move = remember(s, vol, d) { OptionsMath.expectedMove(s, vol, d) }
        val leg = if (isCall) "Call" else "Put"
        CalcRow("$leg premium (per unit)", Fmt.price(premium))
        CalcRow("Delta", Fmt.num(greeks.delta, 3))
        CalcRow("Gamma", Fmt.num(greeks.gamma, 4))
        CalcRow("Theta / day", Fmt.num(greeks.thetaPerDay, 2))
        CalcRow("Vega / 1% IV", Fmt.num(greeks.vegaPerPct, 2))
        if (move > 0.0) {
            val lo = (s - move).coerceAtLeast(0.0)
            val hi = s + move
            CalcRow("Expected move (±1σ, ${Fmt.num(d, 0)} d)", "${Fmt.price(lo)} – ${Fmt.price(hi)}")
            CalcRow("Move size", "±${Fmt.price(move)}")
        } else {
            CalcRow("Expected move (±1σ, ${Fmt.num(d, 0)} d)", "—")
        }
    }
}
