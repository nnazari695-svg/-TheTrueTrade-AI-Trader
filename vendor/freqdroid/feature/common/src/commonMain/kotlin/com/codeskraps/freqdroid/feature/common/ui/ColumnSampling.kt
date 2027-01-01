package com.codeskraps.freqdroid.feature.common.ui

/**
 * The values from index [first] to [last] (inclusive) that share one drawn column, with the
 * lowest and highest of them. A column of one value has [min] == [max].
 */
data class ColumnRange(val first: Int, val last: Int, val min: Double, val max: Double)

/**
 * [values] from [from] to [to] (inclusive) laid out in at most [columns] columns, for charts with
 * more points than pixels: with no more values than columns, one column per value; otherwise each
 * column takes an even share of them and keeps their lowest and highest, so a big win or loss,
 * a peak or a drawdown stays visible however long the history (min/max per column, as plotting
 * libraries thin long series).
 */
fun columnRanges(values: List<Double>, columns: Int, from: Int = 0, to: Int = values.lastIndex): List<ColumnRange> {
    if (values.isEmpty() || to < from || columns <= 0) return emptyList()
    val n = to - from + 1
    if (n <= columns) return (from..to).map { ColumnRange(it, it, values[it], values[it]) }
    return List(columns) { c ->
        val first = from + (c.toLong() * n / columns).toInt()
        val last = from + ((c + 1).toLong() * n / columns).toInt() - 1
        var lo = values[first]
        var hi = lo
        for (i in first + 1..last) {
            val v = values[i]
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        ColumnRange(first, last, lo, hi)
    }
}
