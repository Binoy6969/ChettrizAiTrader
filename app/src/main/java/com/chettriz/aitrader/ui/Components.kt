package com.chettriz.aitrader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.chettriz.aitrader.core.Candle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = DeskSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, DeskOutline.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

/** Solid colour badge with white text — every accent colour is AA-safe under white. */
@Composable
fun Pill(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(50), color = color) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
fun Pill(text: String, color: Color, textColor: Color) {
    Surface(shape = RoundedCornerShape(50), color = color) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
fun StatChip(label: String, value: String, color: Color) {
    Column {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = color.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(label, color = InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(value, color = InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Format a Double as INR currency. */
fun fmtInr(x: Double?): String {
    if (x == null || !x.isFinite()) return "₹0.00"
    val abs = kotlin.math.abs(x)
    val sign = if (x < 0) "-" else ""
    return String.format(java.util.Locale.US, "%s₹%,.2f", sign, abs)
}

/** Shimmer skeleton placeholder — use instead of blank/text-only while loading. */
@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    heightDp: Dp = 16.dp,
    widthDp: Dp? = null,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Box(
        modifier = modifier
            .height(heightDp)
            .let { if (widthDp != null) it.width(widthDp) else it.fillMaxWidth() }
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        DeskSurface2,
                        DeskOutline.copy(alpha = 0.18f),
                        DeskSurface2,
                    ),
                ),
                shape,
            ),
    )
}

/** Stacked skeleton lines for list/table loading states. */
@Composable
fun SkeletonRow(
    modifier: Modifier = Modifier,
    lines: Int = 3,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Column(modifier = modifier) {
        repeat(lines) { i ->
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .padding(bottom = if (i < lines - 1) 8.dp else 0.dp),
                shape = shape,
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .background(SignalCyan, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(8.dp))
        Text(title, color = InkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionText, color = SignalCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
fun StatCard(
    label: String,
    value: String,
    sub: String? = null,
    valueColor: Color = InkPrimary,
    modifier: Modifier = Modifier,
    accent: Color = SignalCyan,
) {
    Card(
        modifier = modifier,
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.07f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(accent, RoundedCornerShape(50)),
                )
                Spacer(Modifier.width(6.dp))
                Text(label.uppercase(), color = InkSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.height(5.dp))
            Text(value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) {
                Spacer(Modifier.height(2.dp))
                Text(sub, color = InkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun PnlText(value: Double, fontSize: Int = 15) {
    val color = when {
        value > 0.005 -> ProfitGreen
        value < -0.005 -> LossRed
        else -> InkSecondary
    }
    Text(Fmt.signedInr(value), color = color, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
}

fun pnlColor(value: Double): Color = when {
    value > 0.005 -> ProfitGreen
    value < -0.005 -> LossRed
    else -> InkSecondary
}

/** Full-width gradient hero card with white content (all hero stops are AA-safe under white). */
@Composable
fun GradientCard(
    colors: List<Color>,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(colors), RoundedCornerShape(22.dp))
            .border(BorderStroke(1.dp, colors.first().copy(alpha = 0.4f)), RoundedCornerShape(22.dp)),
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
    }
}

/** Small coloured rounded tile holding a white icon — quick-action and row accents. */
@Composable
fun IconChip(icon: ImageVector, bg: Color, modifier: Modifier = Modifier, sizeDp: Int = 40, iconDp: Int = 22) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .background(bg, RoundedCornerShape((sizeDp * 0.32f).dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(iconDp.dp))
    }
}

/** Gradient letter tile (symbol initials, strategy monograms) with a white bold label. */
@Composable
fun InitialChip(label: String, seed: String, modifier: Modifier = Modifier, sizeDp: Int = 38, fontSize: Int = 14) {
    val pair = AvatarGradientColors[kotlin.math.abs(seed.hashCode()) % AvatarGradientColors.size]
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .background(Brush.linearGradient(pair), RoundedCornerShape((sizeDp * 0.32f).dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
fun MiniLogo(modifier: Modifier = Modifier, sizeDp: Int = 46) {
    val brush = Brush.linearGradient(listOf(Color(0xFF0E7490), Color(0xFF047857)))
    Box(
        modifier = modifier
            .size(sizeDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape((sizeDp * 0.28f).dp), color = Color.Transparent, border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.6f))) {
            Box(modifier = Modifier.size(sizeDp.dp)) {
                Canvas(modifier = Modifier.fillMaxWidth().height(sizeDp.dp)) {
                    drawRect(brush = brush, size = size)
                    val w = size.width; val h = size.height
                    fun candle(cx: Float, top: Float, bottom: Float, col: Color) {
                        drawLine(col, Offset(cx, top - h * 0.14f), Offset(cx, bottom + h * 0.14f), strokeWidth = w * 0.045f)
                        drawRoundRect(col, topLeft = Offset(cx - w * 0.09f, top), size = Size(w * 0.18f, bottom - top), cornerRadius = CornerRadius(3f, 3f))
                    }
                    candle(w * 0.28f, h * 0.52f, h * 0.74f, CyanBright)
                    candle(w * 0.5f, h * 0.40f, h * 0.62f, Color.White)
                    candle(w * 0.72f, h * 0.28f, h * 0.52f, AmberBright)
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(w * 0.16f, h * 0.82f), Offset(w * 0.48f, h * 0.62f), strokeWidth = w * 0.05f)
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(w * 0.48f, h * 0.62f), Offset(w * 0.84f, h * 0.34f), strokeWidth = w * 0.05f)
                }
            }
        }
    }
}

@Composable
fun LabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    secret: Boolean = false,
    minLines: Int = 1,
) {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = singleLine,
            minLines = minLines,
            isError = isError,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SignalCyan,
                unfocusedBorderColor = DeskOutline,
                focusedContainerColor = DeskSurface,
                unfocusedContainerColor = DeskSurface2.copy(alpha = 0.45f),
                cursorColor = SignalCyan,
                focusedLabelColor = SignalCyan,
                unfocusedLabelColor = InkSecondary,
                focusedTextColor = InkPrimary,
                unfocusedTextColor = InkPrimary,
            ),
        )
        if (supportingText != null) {
            Text(supportingText, color = InkSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp, start = 4.dp))
        }
    }
}

@Composable
fun ChoiceDropdown(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(label, color = InkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = DeskSurface2.copy(alpha = 0.5f), contentColor = InkPrimary),
                border = BorderStroke(1.dp, DeskOutline),
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(selected, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("▾", color = InkSecondary)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(0.85f),
            ) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt, color = if (opt == selected) SignalCyan else InkPrimary) },
                        onClick = { onSelect(opt); expanded = false },
                    )
                }
            }
        }
    }
}

/**
 * Single-select chip row (scrollable horizontally).
 * [onDark] renders the row for gradient hero cards: frosted unselected chips,
 * solid white selected chip with teal text.
 */
@Composable
fun ChipSelectRow(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options.size) { i ->
            val opt = options[i]
            val isSel = opt == selected
            FilterChip(
                modifier = Modifier.heightIn(min = 48.dp),
                selected = isSel,
                onClick = { onSelect(opt) },
                label = { Text(opt, fontSize = 13.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold) },
                colors = if (onDark) {
                    FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        labelColor = Color.White,
                        selectedContainerColor = Color.White,
                        selectedLabelColor = SignalCyan,
                    )
                } else {
                    FilterChipDefaults.filterChipColors(
                        containerColor = DeskSurface2,
                        labelColor = InkSecondary,
                        selectedContainerColor = SignalCyan,
                        selectedLabelColor = Color.White,
                    )
                },
                border = BorderStroke(
                    1.dp,
                    when {
                        onDark && isSel -> Color.Transparent
                        onDark -> Color.White.copy(alpha = 0.45f)
                        isSel -> SignalCyan
                        else -> DeskOutline
                    },
                ),
            )
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeskSurface,
        title = { Text(title, color = InkPrimary, fontWeight = FontWeight.ExtraBold) },
        text = { Text(text, color = InkSecondary, fontSize = 14.sp) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = if (danger) LossRed else SignalCyan, contentColor = Color.White),
            ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary, fontWeight = FontWeight.SemiBold) } },
    )
}

@Composable
fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeskSurface,
        title = { Text(title, color = InkPrimary, fontWeight = FontWeight.ExtraBold) },
        text = { Text(text, color = InkSecondary, fontSize = 14.sp) },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White)) {
                Text("OK", fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
fun EmptyState(text: String, actionText: String? = null, onAction: (() -> Unit)? = null, icon: ImageVector = TrendIcon) {
    AppCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(Brush.linearGradient(HeroGradientColors), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(text, color = InkSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SignalCyan, contentColor = Color.White),
            ) { Text(actionText, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        }
    }
}

@Composable
fun CardDivider() {
    Spacer(Modifier.height(10.dp))
    HorizontalDivider(color = DeskOutline.copy(alpha = 0.7f))
    Spacer(Modifier.height(10.dp))
}

@Composable
fun IconTextButton(icon: ImageVector, label: String, tint: Color = InkSecondary, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun fmtDateTime(ms: Long): String =
    SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN")).format(Date(ms))

fun fmtDate(ms: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale("en", "IN")).format(Date(ms))

/** Change % of [symbol] vs the first candle of the current day in its buffer. */
fun dayChangePct(candles: List<Candle>, ltp: Double): Double {
    if (candles.isEmpty()) return 0.0
    val cal = java.util.Calendar.getInstance()
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
    val startOfDay = cal.timeInMillis
    val ref = candles.firstOrNull { it.time >= startOfDay }?.open ?: candles.first().open
    if (ref == 0.0) return 0.0
    return (ltp - ref) / ref * 100.0
}

fun directionLabel(d: com.chettriz.aitrader.core.Direction): String = when (d) {
    com.chettriz.aitrader.core.Direction.LONG_ONLY -> "Long only"
    com.chettriz.aitrader.core.Direction.SHORT_ONLY -> "Short only"
    com.chettriz.aitrader.core.Direction.LONG_SHORT -> "Long + Short"
}

fun sourceColor(source: String): Color = when (source.lowercase()) {
    "template" -> VioletAccent
    "ai" -> SignalCyan
    else -> GoldAmber
}
