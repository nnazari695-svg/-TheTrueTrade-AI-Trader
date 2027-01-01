package com.codeskraps.freqdroid.feature.dashboard.tradeslog

data class TradeLogEntry(
    val tradeId: Int,
    val pair: String,
    val profitPct: Double,   // profitRatio * 100
    val closeDate: String    // "yyyy-MM-dd"
)

data class TradesLogState(
    /** Every closed trade in scope, oldest first. */
    val entries: List<TradeLogEntry> = emptyList(),
    /** Visible window into [entries]: indices [windowStart, windowEnd] inclusive. */
    val windowStart: Int = 0,
    val windowEnd: Int = 0,
    val isLoading: Boolean = true
)

/** FreqUI's default: the chart opens on the last 50 trades. */
const val TRADES_LOG_MAX_INITIAL = 50

/** Fewest trades the first window shows, however narrow the chart. */
const val TRADES_LOG_MIN_INITIAL = 10

/**
 * How many trades the chart opens on: as many bars as fit [chartWidthDp] at [barDp] each, between
 * [TRADES_LOG_MIN_INITIAL] and FreqUI's [TRADES_LOG_MAX_INITIAL].
 */
fun initialTradeCount(chartWidthDp: Float, barDp: Float = 8f): Int =
    (chartWidthDp / barDp).toInt().coerceIn(TRADES_LOG_MIN_INITIAL, TRADES_LOG_MAX_INITIAL)

/**
 * The window after the trades went from [oldSize] to [newSize]. With [fresh] (first load, another
 * scope) or a window that ended on the latest trade, the last [visible] trades (the old span, when
 * there was one), so new trades come into view; otherwise the window the user picked, kept in range.
 */
fun tradesLogWindow(
    oldStart: Int,
    oldEnd: Int,
    oldSize: Int,
    newSize: Int,
    visible: Int,
    fresh: Boolean
): Pair<Int, Int> {
    if (newSize <= 0) return 0 to 0
    val last = newSize - 1
    if (fresh || oldSize <= 0) return (last - visible + 1).coerceAtLeast(0) to last
    if (oldEnd >= oldSize - 1) {
        val span = oldEnd - oldStart
        return (last - span).coerceAtLeast(0) to last
    }
    val end = oldEnd.coerceAtMost(last)
    return oldStart.coerceIn(0, (end - 1).coerceAtLeast(0)) to end
}
