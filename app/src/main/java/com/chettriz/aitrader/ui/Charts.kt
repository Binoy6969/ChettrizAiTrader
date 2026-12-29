package com.chettriz.aitrader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chettriz.aitrader.core.Candle
import com.chettriz.aitrader.core.ChartMath
import com.chettriz.aitrader.core.Indicators
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Gutter reserved on the right for the price axis; shared by drawing and touch mapping. */
private val ChartGutterRight = 54.dp
private val ChartAxisBottom = 18.dp

/**
 * Optional indicator dot drawn on the chart. [index] is an index into the
 * visible candle window (last 60 bars); when [below] is true the dot sits under
 * the candle's low, otherwise above its high.
 */
@Immutable
data class ChartMarker(
    val index: Int,
    val price: Double,
    val color: Color,
    val label: String = "",
    val below: Boolean = true,
)

@Composable
fun EquityCurveChart(values: List<Double>, modifier: Modifier = Modifier) {
    Box(modifier = modifier.height(130.dp)) {
        if (values.size < 2) {
            Text(
                text = "Not enough trades yet to draw the equity curve.",
                color = InkSecondary,
                modifier = Modifier.align(Alignment.Center),
            )
            return@Box
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Equity curve chart with ${values.size} points" },
        ) {
            val rawMin = values.min()
            val rawMax = values.max()
            val span = if (rawMax - rawMin < 1.0) max(1.0, rawMax * 0.02) else rawMax - rawMin
            val pad = span * 0.12
            val minV = rawMin - pad
            val maxV = rawMax + pad
            fun x(i: Int) = size.width * i / (values.size - 1)
            fun y(v: Double) = size.height - ((v - minV) / (maxV - minV) * size.height).toFloat()

            // faint gridlines
            for (g in 0..3) {
                val gy = size.height * g / 3f
                drawLine(InkPrimary.copy(alpha = 0.08f), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
            }
            val line = Path().apply {
                moveTo(x(0), y(values[0]))
                for (i in 1 until values.size) lineTo(x(i), y(values[i]))
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(x(values.size - 1), size.height)
                lineTo(x(0), size.height)
                close()
            }
            drawPath(
                fill,
                Brush.verticalGradient(
                    listOf(SignalCyan.copy(alpha = 0.30f), SignalCyan.copy(alpha = 0.02f)),
                ),
            )
            drawPath(line, SignalCyan, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
            drawCircle(
                GoldAmber,
                radius = 5f,
                center = Offset(x(values.size - 1), y(values[values.size - 1])),
            )
        }
    }
}

/**
 * Native Compose candlestick chart (no WebView / no JS chart library).
 *
 * Features: TradingView-style crosshair (draggable, defaults to the latest bar)
 * with price and time tags, right-side price axis, bottom time axis, volume
 * bars pane, subtle smooth close line, optional indicator marker dots
 * (VWAP / Supertrend / MACD crosses) and a top-left OHLC legend.
 *
 * Existing call sites `CandleChart(candles, modifier)` keep working: every new
 * parameter has a default.
 */
@Composable
fun CandleChart(
    candles: List<Candle>,
    modifier: Modifier = Modifier,
    selectedCandle: Candle? = null,
    onCandleSelect: ((Candle) -> Unit)? = null,
    showVolume: Boolean = true,
    showSmoothLine: Boolean = true,
    showCrosshair: Boolean = true,
    showIndicatorMarkers: Boolean = true,
    markers: List<ChartMarker> = emptyList(),
) {
    val shown = remember(candles) { candles.takeLast(60) }
    val textMeasurer = rememberTextMeasurer()
    val gutterPx = with(LocalDensity.current) { ChartGutterRight.toPx() }

    var internalSelection by remember { mutableStateOf<Candle?>(null) }
    var touchIndex by remember { mutableStateOf<Int?>(null) }
    val effectiveSelection = selectedCandle ?: internalSelection

    val currentShown = rememberUpdatedState(shown)
    val currentOnSelect = rememberUpdatedState(onCandleSelect)

    // Crosshair position: touch drag wins unless an external selection points elsewhere.
    val activeIndex = run {
        val si = effectiveSelection?.let { shown.indexOf(it) } ?: -1
        val ti = touchIndex
        when {
            ti != null && (si < 0 || si == ti) -> ti.coerceIn(0, shown.lastIndex.coerceAtLeast(0))
            si >= 0 -> si
            ti != null -> ti.coerceIn(0, shown.lastIndex.coerceAtLeast(0))
            else -> shown.lastIndex.coerceAtLeast(0)
        }
    }

    val bounds = remember(shown) { ChartMath.paddedBounds(shown) }
    val decimals = if (bounds == null) 2 else axisDecimals(bounds.span)
    val intradayWindow = shown.size < 2 ||
        (shown.last().time - shown.first().time) <= 2L * 86_400_000L
    val xLabels = remember(shown, intradayWindow) {
        if (shown.isEmpty()) emptyList()
        else listOf(0, shown.size / 2, shown.size - 1).distinct()
            .map { idx -> idx to formatAxisTime(shown[idx].time, intradayWindow) }
    }
    val vwapLine = remember(shown, showIndicatorMarkers) {
        if (showIndicatorMarkers && shown.size >= 30) Indicators.vwap(shown) else emptyList()
    }
    val autoMarkers = remember(shown, showIndicatorMarkers) {
        if (!showIndicatorMarkers) emptyList() else buildIndicatorMarkers(shown)
    }
    val activeMarkers = remember(markers, autoMarkers, shown.size) {
        (markers.ifEmpty { autoMarkers }).filter { it.index in shown.indices }
    }

    Box(
        modifier = modifier
            .height(150.dp)
            .pointerInput(gutterPx) {
                fun pick(x: Float, count: Int): Int {
                    val plotW = (size.width - gutterPx).coerceAtLeast(1f)
                    val i = ((x.coerceIn(0f, plotW) / plotW) * count).toInt()
                    return i.coerceIn(0, count - 1)
                }
                detectTapGestures { offset ->
                    val cs = currentShown.value
                    if (cs.isEmpty()) return@detectTapGestures
                    val i = pick(offset.x, cs.size)
                    val candle = cs[i]
                    touchIndex = i
                    internalSelection = candle
                    currentOnSelect.value?.invoke(candle)
                }
            }
            .pointerInput(gutterPx) {
                fun pick(x: Float, count: Int): Int {
                    val plotW = (size.width - gutterPx).coerceAtLeast(1f)
                    val i = ((x.coerceIn(0f, plotW) / plotW) * count).toInt()
                    return i.coerceIn(0, count - 1)
                }
                detectDragGestures(
                    onDragStart = { offset ->
                        val cs = currentShown.value
                        if (cs.isNotEmpty()) {
                            val i = pick(offset.x, cs.size)
                            touchIndex = i
                            internalSelection = cs[i]
                        }
                    },
                    onDrag = { change, _ ->
                        val cs = currentShown.value
                        if (cs.isNotEmpty()) {
                            val i = pick(change.position.x, cs.size)
                            touchIndex = i
                            internalSelection = cs[i]
                        }
                        change.consume()
                    },
                )
            },
    ) {
        if (shown.size < 2 || bounds == null) {
            Text("No candle data yet.", color = InkSecondary, modifier = Modifier.align(Alignment.Center))
            return@Box
        }

        val hasVolume = showVolume && shown.any { it.volume > 0L }
        val active = shown[activeIndex]

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = "Candlestick chart, last ${shown.size} candles, close ${axisLabel(active.close, decimals)}"
                },
        ) {
            val gutterRight = ChartGutterRight.toPx()
            val axisBottom = ChartAxisBottom.toPx()
            val plotW = (size.width - gutterRight).coerceAtLeast(1f)
            val plotH = (size.height - axisBottom).coerceAtLeast(1f)

            val paneGap = if (hasVolume) 4.dp.toPx() else 0f
            val volumeH = if (hasVolume) min(plotH * 0.24f, 34.dp.toPx()) else 0f
            val priceTop = 2.dp.toPx()
            val priceBottom = (plotH - volumeH - paneGap).coerceAtLeast(priceTop + 24f)
            val volTop = priceBottom + paneGap
            val volBottom = plotH

            val minV = bounds.low
            val maxV = bounds.high
            val span = (maxV - minV).coerceAtLeast(1e-9)
            fun yOf(v: Double): Float =
                (priceBottom - ((v - minV) / span).toFloat() * (priceBottom - priceTop)).toFloat()

            val count = shown.size
            val slot = plotW / count
            fun cxOf(i: Int): Float = slot * i + slot / 2f

            val axisStyle = TextStyle(
                color = InkSecondary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )

            // ---- grid + right-hand price axis ----
            for (g in 0..3) {
                val f = g / 3f
                val gy = priceTop + (priceBottom - priceTop) * f
                drawLine(
                    InkPrimary.copy(alpha = 0.08f),
                    Offset(0f, gy),
                    Offset(plotW, gy),
                    strokeWidth = 1f,
                )
                val pv = maxV - span * f
                val layout = textMeasurer.measure(axisLabel(pv, decimals), axisStyle)
                val ty = (gy - layout.size.height / 2f).coerceIn(0f, (plotH - layout.size.height).coerceAtLeast(0f))
                drawText(layout, topLeft = Offset(plotW + 5.dp.toPx(), ty))
            }

            // ---- bottom time axis ----
            xLabels.forEach { (idx, label) ->
                val layout = textMeasurer.measure(label, axisStyle)
                val minX = 2.dp.toPx()
                val maxX = (plotW - layout.size.width - minX).coerceAtLeast(minX)
                val lx = (cxOf(idx) - layout.size.width / 2f).coerceIn(minX, maxX)
                drawText(layout, topLeft = Offset(lx, plotH + 2.dp.toPx()))
            }

            // axis separators
            drawLine(DeskOutline.copy(alpha = 0.7f), Offset(plotW, 0f), Offset(plotW, plotH), strokeWidth = 1f)
            drawLine(DeskOutline.copy(alpha = 0.7f), Offset(0f, plotH), Offset(size.width, plotH), strokeWidth = 1f)

            // ---- active candle highlight band ----
            if (activeIndex in shown.indices) {
                drawRect(
                    InkPrimary.copy(alpha = 0.045f),
                    topLeft = Offset(slot * activeIndex, priceTop),
                    size = Size(slot, priceBottom - priceTop),
                )
            }

            // ---- volume pane ----
            if (hasVolume) {
                val maxVol = ChartMath.maxVolume(shown).coerceAtLeast(1L).toFloat()
                drawLine(InkPrimary.copy(alpha = 0.10f), Offset(0f, volTop), Offset(plotW, volTop), strokeWidth = 1f)
                val volRange = (volBottom - volTop - 2.dp.toPx()).coerceAtLeast(1f)
                shown.forEachIndexed { i, c ->
                    if (c.volume <= 0L) return@forEachIndexed
                    val h = (c.volume.toFloat() / maxVol) * volRange
                    val barW = max(1.5f, slot * 0.62f)
                    val col = if (ChartMath.isBullish(c)) ProfitGreen else LossRed
                    drawRoundRect(
                        color = col.copy(alpha = 0.35f),
                        topLeft = Offset(cxOf(i) - barW / 2f, volBottom - h),
                        size = Size(barW, max(1.5f, h)),
                        cornerRadius = CornerRadius(1f, 1f),
                    )
                }
            }

            // ---- subtle VWAP dashed line (same window as auto markers) ----
            if (vwapLine.size == count && count >= 2) {
                val vwapPath = Path()
                var started = false
                vwapLine.forEachIndexed { i, v ->
                    if (v.isFinite()) {
                        if (!started) {
                            vwapPath.moveTo(cxOf(i), yOf(v))
                            started = true
                        } else {
                            vwapPath.lineTo(cxOf(i), yOf(v))
                        }
                    }
                }
                if (started) {
                    drawPath(
                        vwapPath,
                        SignalCyan.copy(alpha = 0.50f),
                        style = Stroke(
                            width = 1.2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)),
                        ),
                    )
                }
            }

            // ---- smooth close-price line overlay ----
            if (showSmoothLine && count >= 2) {
                val line = Path().apply {
                    moveTo(cxOf(0), yOf(shown[0].close))
                    for (i in 1 until count) {
                        val x0 = cxOf(i - 1)
                        val x1 = cxOf(i)
                        val y0 = yOf(shown[i - 1].close)
                        val y1 = yOf(shown[i].close)
                        if (count >= 3) {
                            quadraticBezierTo((x0 + x1) / 2f, (y0 + y1) / 2f, x1, y1)
                        } else {
                            lineTo(x1, y1)
                        }
                    }
                }
                drawPath(line, SignalCyan.copy(alpha = 0.85f), style = Stroke(width = 1.6f, cap = StrokeCap.Round))
                val lastCloseY = yOf(shown[count - 1].close)
                val lastCloseX = cxOf(count - 1)
                drawCircle(DeskSurface, radius = 3.5f, center = Offset(lastCloseX, lastCloseY))
                drawCircle(SignalCyan, radius = 2.2f, center = Offset(lastCloseX, lastCloseY))
            }

            // ---- candles ----
            val bodyW = max(2f, slot * 0.62f)
            val wickW = max(1f, bodyW * 0.16f)
            shown.forEachIndexed { i, c ->
                val cx = cxOf(i)
                val up = ChartMath.isBullish(c)
                val col = if (up) ProfitGreen else LossRed
                val isActive = i == activeIndex
                drawLine(
                    col,
                    Offset(cx, yOf(c.high)),
                    Offset(cx, yOf(c.low)),
                    strokeWidth = if (isActive) wickW * 1.3f else wickW,
                    cap = StrokeCap.Round,
                )
                val top = min(yOf(c.open), yOf(c.close))
                val bottom = max(yOf(c.open), yOf(c.close))
                val bodyH = max(1.5f, bottom - top)
                val bodyTop = (top + bottom) / 2f - bodyH / 2f
                drawRoundRect(
                    color = col,
                    topLeft = Offset(cx - bodyW / 2f, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(1.5f, 1.5f),
                )
            }

            // ---- indicator marker dots (graceful no-op when none) ----
            activeMarkers.forEach { m ->
                val c = shown.getOrNull(m.index) ?: return@forEach
                val cx = cxOf(m.index)
                val baseY = if (m.below) yOf(c.low) + 6.dp.toPx() else yOf(c.high) - 6.dp.toPx()
                val cy = baseY.coerceIn(priceTop + 4.dp.toPx(), (priceBottom - 4.dp.toPx()).coerceAtLeast(priceTop + 4.dp.toPx()))
                val r = 3.6.dp.toPx()
                drawCircle(DeskSurface, radius = r, center = Offset(cx, cy))
                drawCircle(m.color, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.4f))
                drawCircle(m.color, radius = r * 0.55f, center = Offset(cx, cy))
            }

            // ---- TradingView-style crosshair + tags ----
            if (showCrosshair && activeIndex in shown.indices) {
                val c = shown[activeIndex]
                val cx = cxOf(activeIndex)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                drawLine(
                    InkPrimary.copy(alpha = 0.35f),
                    Offset(cx, priceTop),
                    Offset(cx, volBottom),
                    strokeWidth = 1f,
                    pathEffect = dash,
                )
                val cy = yOf(c.close)
                drawLine(
                    InkPrimary.copy(alpha = 0.28f),
                    Offset(0f, cy),
                    Offset(plotW, cy),
                    strokeWidth = 1f,
                    pathEffect = dash,
                )
                val up = ChartMath.isBullish(c)
                val tagColor = if (up) ProfitGreen else LossRed
                drawCircle(tagColor, radius = 2.6f, center = Offset(cx, cy))

                val tagStyle = TextStyle(
                    color = Color.White,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                val padH = 4.dp.toPx()
                val padV = 2.dp.toPx()

                // price tag in the right gutter
                val priceLayout = textMeasurer.measure(axisLabel(c.close, decimals), tagStyle)
                val tagLeft = plotW + 2.dp.toPx()
                val tagW = (size.width - tagLeft - 1.dp.toPx()).coerceAtLeast(priceLayout.size.width + padH)
                val tagH = priceLayout.size.height + padV * 2
                val tagTop = (cy - tagH / 2f).coerceIn(priceTop, (priceBottom - tagH).coerceAtLeast(priceTop))
                drawRoundRect(
                    color = tagColor,
                    topLeft = Offset(tagLeft, tagTop),
                    size = Size(tagW, tagH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                drawText(priceLayout, topLeft = Offset(tagLeft + padH, tagTop + padV))

                // time tag on the bottom axis
                val timeLayout = textMeasurer.measure(formatAxisTime(c.time, intradayWindow), tagStyle)
                val tW = timeLayout.size.width + padH * 2
                val tH = timeLayout.size.height + padV * 2
                val tLeft = (cx - tW / 2f).coerceIn(0f, (plotW - tW).coerceAtLeast(0f))
                val tTop = plotH + 1.dp.toPx()
                drawRoundRect(
                    color = InkPrimary,
                    topLeft = Offset(tLeft, tTop),
                    size = Size(tW, tH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                drawText(timeLayout, topLeft = Offset(tLeft + padH, tTop + padV))
            }
        }

        // OHLC legend for the active (crosshair) candle, top-left like TradingView.
        val legendUp = ChartMath.isBullish(active)
        Text(
            text = "O ${axisLabel(active.open, decimals)}  H ${axisLabel(active.high, decimals)}  " +
                "L ${axisLabel(active.low, decimals)}  C ${axisLabel(active.close, decimals)}",
            color = if (legendUp) ProfitGreen else LossRed,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 4.dp, top = 4.dp)
                .background(DeskSurface.copy(alpha = 0.82f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

/** Price-axis decimals adapted to the visible price span. */
private fun axisDecimals(span: Double): Int = when {
    !span.isFinite() || span <= 0.0 -> 2
    span >= 50.0 -> 0
    span >= 5.0 -> 1
    else -> 2
}

private fun axisLabel(v: Double, decimals: Int): String = Fmt.num(v, decimals)

/** Candles are epoch millis; tolerate feeds that send epoch seconds. */
private fun formatAxisTime(time: Long, intraday: Boolean): String {
    val ms = if (time in 1L..9_999_999_999L) time * 1000L else time
    val fmt = if (intraday) SimpleDateFormat("HH:mm", Locale.US) else SimpleDateFormat("dd MMM", Locale.US)
    return fmt.format(Date(ms))
}

/**
 * Derives indicator marker dots from the visible candles: VWAP crosses,
 * Supertrend flips and MACD/signal-line crosses. Empty for very short series.
 */
private fun buildIndicatorMarkers(candles: List<Candle>): List<ChartMarker> {
    if (candles.size < 30) return emptyList()
    val out = ArrayList<ChartMarker>()

    val vwap = Indicators.vwap(candles)
    if (vwap.size == candles.size) {
        for (i in 1 until candles.size) {
            val d0 = candles[i - 1].close - vwap[i - 1]
            val d1 = candles[i].close - vwap[i]
            when {
                d0 <= 0.0 && d1 > 0.0 ->
                    out += ChartMarker(i, candles[i].low, SignalCyan, "VWAP", below = true)
                d0 >= 0.0 && d1 < 0.0 ->
                    out += ChartMarker(i, candles[i].high, SignalCyan, "VWAP", below = false)
            }
        }
    }

    val st = Indicators.supertrend(candles)
    if (st.size == candles.size) {
        for (i in 1 until candles.size) {
            val a = st[i - 1]
            val b = st[i]
            if (a.isNaN() || b.isNaN()) continue
            val side0 = candles[i - 1].close >= a
            val side1 = candles[i].close >= b
            if (side0 != side1) {
                if (side1) out += ChartMarker(i, candles[i].low, ProfitGreen, "Supertrend", below = true)
                else out += ChartMarker(i, candles[i].high, LossRed, "Supertrend", below = false)
            }
        }
    }

    val macd = Indicators.macd(candles.map { it.close })
    val first = macd.indexOfFirst { it != null }
    if (first >= 0) {
        val macdDrop = DoubleArray(macd.size - first) { macd[first + it] ?: 0.0 }
        val signal = Indicators.ema(macdDrop.toList(), 9)
        for (j in 9 until macdDrop.size) {
            val sig0 = signal[j - 1] ?: continue
            val sig1 = signal[j] ?: continue
            val d0 = macdDrop[j - 1] - sig0
            val d1 = macdDrop[j] - sig1
            val barIdx = first + j
            when {
                d0 <= 0.0 && d1 > 0.0 ->
                    out += ChartMarker(barIdx, candles[barIdx].low, GoldAmber, "MACD", below = true)
                d0 >= 0.0 && d1 < 0.0 ->
                    out += ChartMarker(barIdx, candles[barIdx].high, VioletAccent, "MACD", below = false)
            }
        }
    }
    return out
}

@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, smooth: Boolean = false) {
    Box(modifier = modifier.height(38.dp)) {
        if (values.size < 2) return@Box
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Sparkline trend chart" },
        ) {
            val minV = values.min()
            val maxV = values.max()
            val span = if (maxV - minV < 0.01) 1.0 else maxV - minV
            val pad = span * 0.15
            fun x(i: Int) = size.width * i / (values.size - 1)
            fun y(v: Double) =
                (size.height - ((v - (minV - pad)) / (span + 2 * pad) * size.height)).toFloat()
            val path = Path().apply {
                moveTo(x(0), y(values[0]))
                if (smooth && values.size >= 3) {
                    for (i in 1 until values.size) {
                        val cx = (x(i - 1) + x(i)) / 2f
                        val cy = (y(values[i - 1]) + y(values[i])) / 2f
                        quadraticBezierTo(cx, cy, x(i), y(values[i]))
                    }
                } else {
                    for (i in 1 until values.size) lineTo(x(i), y(values[i]))
                }
            }
            drawPath(path, color, style = Stroke(width = 2.2f, cap = StrokeCap.Round))
            drawCircle(color, radius = 3.5f, center = Offset(x(values.size - 1), y(values[values.size - 1])))
        }
    }
}
