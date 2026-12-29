package com.chettriz.aitrader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

/**
 * Strategy payoff simulator for options (long CALL / long PUT).
 *
 * All math is pure Compose-side Kotlin — no core changes, no network, no
 * broker dependency. Results are educational estimates, not broker fills.
 */
enum class OptionType { CALL, PUT }

data class PayoffRow(val spot: Double, val payoff: Double, val pnl: Double)

data class PayoffResult(
    val breakeven: Double,
    val maxProfit: Double, // Double.POSITIVE_INFINITY for a long call
    val maxLoss: Double,
    val currentPayoff: Double,
    val rows: List<PayoffRow>,
)

/** Payoff at expiry for a long option position: max(0, spot - strike) - premium (call), mirrored for put. */
fun optionsPayoff(type: OptionType, spot: Double, strike: Double, premium: Double, qty: Int): PayoffResult {
    require(strike > 0) { "strike must be positive" }
    require(premium >= 0) { "premium must be non-negative" }
    require(qty > 0) { "qty must be positive" }
    val intrinsic = when (type) {
        OptionType.CALL -> max(0.0, spot - strike)
        OptionType.PUT -> max(0.0, strike - spot)
    }
    val payoff = intrinsic - premium
    val currentPayoff = payoff * qty
    val breakeven = when (type) {
        OptionType.CALL -> strike + premium
        OptionType.PUT -> strike - premium
    }
    val maxLoss = premium * qty
    val maxProfit = when (type) {
        OptionType.CALL -> Double.POSITIVE_INFINITY
        OptionType.PUT -> max(0.0, strike - premium) * qty
    }
    val lo = spot * 0.8
    val hi = spot * 1.2
    val step = (hi - lo) / 4.0
    val rows = List(5) { i ->
        val s = lo + step * i
        val int = when (type) {
            OptionType.CALL -> max(0.0, s - strike)
            OptionType.PUT -> max(0.0, strike - s)
        }
        PayoffRow(s, int - premium, (int - premium) * qty)
    }
    return PayoffResult(breakeven, maxProfit, maxLoss, currentPayoff, rows)
}

private fun money(v: Double) = Fmt.inr(v)
private fun price(v: Double) = Fmt.price(v)
private fun pnl(v: Double) = Fmt.signedInr(v)
private fun maxProfitLabel(r: PayoffResult): String = if (r.maxProfit.isInfinite()) "Unlimited" else money(r.maxProfit)

/** Compact stat pill reused inside the payoff results card. */
@Composable
private fun PayoffStat(label: String, value: String, color: Color = InkPrimary) {
    Column(modifier = Modifier) {
        Text(label, color = InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/**
 * OptionsPayoffCard — self-contained payoff simulator card.
 *
 * [state] and [vm] are accepted so the card fits the (state, vm) signature used
 * across the desk; the simulator itself runs on local input state.
 */
@Composable
fun OptionsPayoffCard(state: UiState, vm: TraderViewModel) {
    var spot by remember { mutableStateOf("") }
    var strike by remember { mutableStateOf("") }
    var premium by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var type by remember { mutableStateOf(OptionType.CALL) }

    val s = spot.toDoubleOrNull()?.takeUnless { it > 0 } ?: 0.0
    val k = strike.toDoubleOrNull()?.takeUnless { it > 0 } ?: 0.0
    val p = premium.toDoubleOrNull()?.takeUnless { it >= 0 } ?: 0.0
    val q = qty.toIntOrNull()?.takeUnless { it > 0 } ?: 1
    val ready = s > 0 && k > 0 && q > 0
    val result = if (ready) optionsPayoff(type, s, k, p, q) else null

    AppCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("Options payoff simulator", "Clear", { spot = ""; strike = ""; premium = ""; qty = "1"; type = OptionType.CALL })
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier) {
                    LabeledField(value = spot, onValueChange = { spot = it }, label = "Spot price (₹)", keyboardType = KeyboardType.Decimal)
                    Spacer(Modifier.height(10.dp))
                    LabeledField(value = strike, onValueChange = { strike = it }, label = "Strike (₹)", keyboardType = KeyboardType.Decimal)
                }
                Column(modifier = Modifier) {
                    LabeledField(value = premium, onValueChange = { premium = it }, label = "Premium paid (₹)", keyboardType = KeyboardType.Decimal)
                    Spacer(Modifier.height(10.dp))
                    LabeledField(value = qty, onValueChange = { qty = it }, label = "Qty / lots", keyboardType = KeyboardType.Number)
                }
                Column(modifier = Modifier) {
                    Text("Option type", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(OptionType.CALL, OptionType.PUT).forEach { t ->
                            val sel = type == t
                            FilterChip(
                                selected = sel,
                                onClick = { type = t },
                                label = { Text(t.name, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = if (sel) SignalCyan else DeskSurface2,
                                    labelColor = if (sel) Color.White else InkSecondary,
                                    selectedContainerColor = SignalCyan,
                                    selectedLabelColor = Color.White,
                                ),
                                border = BorderStroke(1.dp, if (sel) SignalCyan else DeskOutline),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (result == null) {
                Surface(
                    color = DeskSurface2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Text("Enter spot, strike, premium and qty to see expiry payoff and P&L.", color = InkSecondary, fontSize = 13.sp)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PayoffStat("Breakeven", price(result.breakeven), SignalCyan)
                    PayoffStat("Max profit", maxProfitLabel(result), ProfitGreen)
                    PayoffStat("Max loss", "−${money(result.maxLoss)}", LossRed)
                    PayoffStat("Current P&L", pnl(result.currentPayoff), if (result.currentPayoff >= 0) ProfitGreen else LossRed)
                }
                Spacer(Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.card,
                    colors = CardDefaults.cardColors(containerColor = DeskSurface2),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = BorderStroke(1.dp, DeskOutline.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Payoff table (spot ±20%)", color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        result.rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(price(row.spot), color = InkSecondary, fontSize = 12.sp, modifier = Modifier, maxLines = 1)
                                Text(price(row.payoff), color = InkPrimary, fontSize = 12.sp, modifier = Modifier, maxLines = 1)
                                Text(pnl(row.pnl), color = if (row.pnl >= 0) ProfitGreen else LossRed, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier, maxLines = 1)
                            }
                            if (idx < result.rows.size - 1) {
                                Box(
                                    modifier = Modifier
                                        .height(1.dp)
                                        .fillMaxWidth()
                                        .background(DeskOutline.copy(alpha = 0.3f)),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Long ${type.name}: payoff = max(0, spot − strike) − premium per lot; P&L = payoff × qty. " +
                        "Breakeven = ${price(result.breakeven)}. Max loss is the premium paid; long-call profit is uncapped.",
                    color = InkSecondary, fontSize = 11.sp, lineHeight = 17.sp,
                )
            }
        }
    }
}

/**
 * OptionsPayoffScreen — full screen: header, input card, results, "Add to strategy" note.
 */
@Composable
fun OptionsPayoffScreen(state: UiState, vm: TraderViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GradientCard(colors = HeroGradientColors) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(TrendIcon, SignalCyan.copy(alpha = 0.22f), sizeDp = 40, iconDp = 18)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier) {
                    Text("Options Payoff", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Long option expiry payoff & P&L simulator — educational estimates, not broker fills.", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp)
                }
            }
        }
        OptionsPayoffCard(state, vm)
        Spacer(Modifier.height(12.dp))
        AppCard {
            Column(modifier = Modifier.padding(16.dp)) {
                SectionTitle("Add to strategy")
                Text("Use the breakeven, max profit and max loss above to size an options leg in a strategy, then backtest and deploy it from the Strategies desk.", color = InkSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {},
                    border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) { Text("Note: wire strategy creation from Strategies screen", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(8.dp))
                Text("Estimates ignore GST, stamp duty, brokerage and slippage. Verify any live order in your broker app.", color = InkSecondary, fontSize = 11.sp)
            }
        }
    }
}
