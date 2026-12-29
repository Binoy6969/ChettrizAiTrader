package com.chettriz.aitrader.core

/**
 * Shared models for the Chettriz AI Trader core lane. All core classes live in the
 * single package `com.chettriz.aitrader.core` so the UI lane imports one package.
 *
 * Conventions:
 * - [Candle.time] is epoch **milliseconds**.
 * - Money/price values are raw [Double]s (no rounding applied by the engine except
 *   where a function documents it).
 * - Percent fields (slPct, tpPct, trailingPct) are in percent units: 0.5 means 0.5%.
 */

data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
)

enum class Combine { AND, OR }

enum class Op { GT, LT, GTE, LTE, CROSSES_ABOVE, CROSSES_BELOW }

/** Indicator series a [Condition] side can refer to. MACD is the MACD line (EMA12 - EMA26). */
enum class SeriesKind { CLOSE, EMA, SMA, RSI, MACD }

/**
 * One comparison. If [rightKind] is null the right-hand side is the constant
 * [rightValue] (which must then be non-null for the condition to ever be true);
 * otherwise the right-hand side is the series `rightKind` with period [rightPeriod].
 */
data class Condition(
    val leftKind: SeriesKind,
    val leftPeriod: Int,
    val op: Op,
    val rightKind: SeriesKind? = null,
    val rightPeriod: Int = 0,
    val rightValue: Double? = null,
)

data class Rule(
    val combine: Combine,
    val conditions: List<Condition>,
)

enum class Direction { LONG_ONLY, SHORT_ONLY, LONG_SHORT }

data class Strategy(
    val id: String,
    val name: String,
    val symbol: String,
    val timeframe: String,
    val capital: Double,
    val qty: Int,
    val direction: Direction,
    val slPct: Double,
    val tpPct: Double,
    val trailingPct: Double,
    val rule: Rule,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val source: String = "manual",
)

/**
 * A completed round-trip trade.
 * [side] is "LONG" or "SHORT". [reason] is one of
 * "SIGNAL" (opposite-signal exit), "SL", "TP", "TRAIL" (trailing stop),
 * "EXIT" (generic), "STOP" / "END" (force-closed at end of data).
 * [pnl] is net of charges already.
 */
data class ClosedTrade(
    val id: String,
    val strategyId: String,
    val strategyName: String,
    val symbol: String,
    val side: String,
    val entryTime: Long,
    val exitTime: Long,
    val entryPrice: Double,
    val exitPrice: Double,
    val qty: Int,
    val pnl: Double,
    val reason: String,
)
