package com.codeskraps.freqdroid.feature.common.ui

/** The index in [times] (oldest first) nearest to [t]; the earlier one on a tie. */
internal fun nearestIndex(times: List<Long>, t: Long): Int {
    if (times.isEmpty()) return 0
    var lo = 0
    var hi = times.lastIndex
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (times[mid] < t) lo = mid + 1 else hi = mid
    }
    // lo is the first at or after t: the one before it may be nearer.
    return if (lo > 0 && t - times[lo - 1] <= times[lo] - t) lo - 1 else lo
}

/** What a drag on [RangeSelector] holds: a grip, the window, or nothing. */
internal enum class DragTarget { LEFT, RIGHT, MIDDLE, NONE }

/**
 * Where a drag of [dtMs] on a time-spaced [RangeSelector] puts the window that was [s0]..[e0]
 * (indices into [times]) when it started: a grip goes to the index nearest its new moment,
 * keeping at least one step from the other edge; the window moves by time, as far as the history
 * goes, each edge to the index nearest it. Null when nothing moves.
 */
internal fun draggedWindow(times: List<Long>, target: DragTarget, s0: Int, e0: Int, dtMs: Long): Pair<Int, Int>? {
    val last = times.lastIndex
    if (last < 1) return null
    val moved = when (target) {
        DragTarget.LEFT -> nearestIndex(times, times[s0] + dtMs).coerceIn(0, e0 - 1) to e0
        DragTarget.RIGHT -> s0 to nearestIndex(times, times[e0] + dtMs).coerceIn(s0 + 1, last)
        DragTarget.MIDDLE -> {
            val dt = dtMs.coerceIn(times[0] - times[s0], times[last] - times[e0])
            var s = nearestIndex(times, times[s0] + dt)
            var e = nearestIndex(times, times[e0] + dt)
            if (e <= s) {
                if (s >= last) s = last - 1
                e = s + 1
            }
            s to e
        }
        DragTarget.NONE -> return null
    }
    return moved.takeIf { it != (s0 to e0) }
}

/**
 * [values] at [times] (oldest first) in [columns] pixel columns across their span: each
 * column's lowest and highest value, and a column with none the value before it, flat, as a
 * running total stays between trades. Empty without two values.
 */
internal fun timeColumns(values: List<Double>, times: List<Long>, columns: Int): List<ClosedFloatingPointRange<Double>> {
    if (values.size < 2 || times.size != values.size || columns <= 0) return emptyList()
    val start = times.first()
    val span = (times.last() - start).coerceAtLeast(1L)
    val lo = DoubleArray(columns) { Double.NaN }
    val hi = DoubleArray(columns) { Double.NaN }
    for (i in values.indices) {
        val c = ((times[i] - start).toDouble() / span * columns).toInt().coerceIn(0, columns - 1)
        val v = values[i]
        if (lo[c].isNaN() || v < lo[c]) lo[c] = v
        if (hi[c].isNaN() || v > hi[c]) hi[c] = v
    }
    var carried = values.first()
    // The value a column ends on, to carry: its points' last.
    val lastIn = DoubleArray(columns) { Double.NaN }
    for (i in values.indices) {
        val c = ((times[i] - start).toDouble() / span * columns).toInt().coerceIn(0, columns - 1)
        lastIn[c] = values[i]
    }
    return List(columns) { c ->
        if (lo[c].isNaN()) carried..carried
        else (minOf(lo[c], carried)..maxOf(hi[c], carried)).also { carried = lastIn[c] }
    }
}
