package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs

/**
 * The cumulative profit of [closed]: a 0 when the first of them opened, then each one's running
 * total at its close, oldest first, with when it opened ([CumulativePoint.openedMs]). Trades
 * without a close date are left out. Empty without one.
 */
fun cumulativePointsOf(closed: List<Trade>): List<CumulativePoint> {
    val sorted = closed
        .mapNotNull { t -> t.closeDate?.let { parseDateToEpochMs(it) }?.let { t to it } }
        .sortedBy { it.second }
    if (sorted.isEmpty()) return emptyList()
    val first = sorted.mapNotNull { parseDateToEpochMs(it.first.openDate) }.minOrNull() ?: sorted.first().second
    var cum = 0.0
    return listOf(CumulativePoint(timestampMs = minOf(first, sorted.first().second), cumProfit = 0.0)) +
        sorted.map { (trade, closedMs) ->
            cum += trade.profitAbs
            CumulativePoint(timestampMs = closedMs, cumProfit = cum, openedMs = parseDateToEpochMs(trade.openDate))
        }
}

/**
 * The moments a cumulative chart of [points] spans: its first point to its last, or to now when
 * the open trades' projection shows ([withProjection]), so the dashed step lands at the present.
 * Give the chart under it (`EdgeChart`) the same end so their x line up. Null without points.
 */
fun cumulativeSpan(points: List<CumulativePoint>, withProjection: Boolean, nowMs: Long = currentTimeMillis()): LongRange? {
    if (points.isEmpty()) return null
    val start = points.first().timestampMs
    val last = points.last().timestampMs
    return start..(if (withProjection) maxOf(last, nowMs) else last)
}

/** Where a moment is across a plot spaced by time: [span] onto [left]..[left] + [width]. */
internal class TimeScale(private val span: LongRange, private val left: Float, private val width: Float) {
    fun x(ms: Long): Float {
        val length = span.last - span.first
        if (length <= 0L) return left + width / 2f
        return left + ((ms - span.first).coerceIn(0L, length).toDouble() / length * width).toFloat()
    }
}
