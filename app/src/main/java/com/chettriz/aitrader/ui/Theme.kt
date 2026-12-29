package com.chettriz.aitrader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import java.text.NumberFormat
import java.util.Locale

/**
 * Chettriz bright palette (light-first redesign).
 *
 * Very light blue-grey background, white cards, and deep-but-vivid accents
 * chosen so every pairing passes AA: accent text on white, and white text on
 * solid accent fills (buttons, pills, gradient heroes) all stay >= 4.5:1.
 * The old navy survives only as ink colour and inside gradient hero cards.
 * Constant names are kept from the dark theme so call sites keep working;
 * only the values changed.
 */
val DeskBg = Color(0xFFF6F9FC)
val DeskSurface = Color(0xFFFFFFFF)
val DeskSurface2 = Color(0xFFEDF3F8)
val DeskOutline = Color(0xFFC9DBEC)
val SignalCyan = Color(0xFF0E7490)
val ProfitGreen = Color(0xFF047857)
val GoldAmber = Color(0xFFB45309)
val LossRed = Color(0xFFC81E1E)
val VioletAccent = Color(0xFF7C3AED)
val InkPrimary = Color(0xFF0F1F33)
val InkSecondary = Color(0xFF50627A)

/** Bright decorative stops for gradients/dots only — never used for text. */
val CyanBright = Color(0xFF06B6D4)
val EmeraldBright = Color(0xFF10B981)
val AmberBright = Color(0xFFF59E0B)
val PinkAccent = Color(0xFFDB2777)

/** Hero gradient: deep teal -> emerald, white text stays AA on both stops. */
val HeroGradientColors = listOf(Color(0xFF0E7490), Color(0xFF047857))

/** Violet hero used for AI-flavoured cards (wizard, coach headers). */
val VioletGradientColors = listOf(Color(0xFF6D28D9), Color(0xFF7C3AED))

/** Shared shape tokens so every card/chip/input uses one radius family. */
object AppShapes {
    val card = RoundedCornerShape(16.dp)
    val chip = RoundedCornerShape(50.dp)
    val input = RoundedCornerShape(12.dp)
    val pill = RoundedCornerShape(50.dp)
    val hero = RoundedCornerShape(22.dp)
}

/** Colour pairs for letter avatars; white bold initials stay readable on both stops. */
val AvatarGradientColors: List<List<Color>> = listOf(
    listOf(Color(0xFF0E7490), Color(0xFF047857)),
    listOf(Color(0xFF6D28D9), Color(0xFFDB2777)),
    listOf(Color(0xFF0E7490), Color(0xFF6D28D9)),
    listOf(Color(0xFF92400E), Color(0xFFB45309)),
)

private val BrightColors = lightColorScheme(
    primary = SignalCyan,
    onPrimary = Color.White,
    secondary = ProfitGreen,
    onSecondary = Color.White,
    tertiary = GoldAmber,
    onTertiary = Color.White,
    error = LossRed,
    onError = Color.White,
    background = DeskBg,
    onBackground = InkPrimary,
    surface = DeskSurface,
    onSurface = InkPrimary,
    surfaceVariant = DeskSurface2,
    onSurfaceVariant = InkSecondary,
    outline = DeskOutline,
    outlineVariant = Color(0xFFDCE7F2),
)

private val ChettrizTypography = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

@Composable
fun ChettrizTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = BrightColors, typography = ChettrizTypography, content = content)
}

/** Money/percent formatting with Indian digit grouping (₹1,00,000). */
object Fmt {
    private fun grouped(decimals: Int): NumberFormat =
        NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }

    /** ₹1,00,000 — account money, whole rupees. */
    fun inr(v: Double): String = "₹" + grouped(0).format(v)

    /** ₹24,350.50 — prices keep paise when it matters. */
    fun price(v: Double): String = "₹" + grouped(2).format(v)

    /** Signed account money: +₹12,400 / −₹1,200. */
    fun signedInr(v: Double): String {
        val sign = when {
            v > 0.005 -> "+"
            v < -0.005 -> "−"
            else -> ""
        }
        return sign + "₹" + grouped(0).format(kotlin.math.abs(v))
    }

    /** Signed percent: +1.23% */
    fun pct(v: Double): String {
        val sign = when {
            v > 0.0005 -> "+"
            v < -0.0005 -> "−"
            else -> ""
        }
        return sign + grouped(2).format(kotlin.math.abs(v)) + "%"
    }

    /** Unsigned percent: 1.23% */
    fun plainPct(v: Double): String = grouped(2).format(v) + "%"

    fun num(v: Double, decimals: Int = 2): String = grouped(decimals).format(v)

    fun qty(v: Int): String = grouped(0).format(v)
}
