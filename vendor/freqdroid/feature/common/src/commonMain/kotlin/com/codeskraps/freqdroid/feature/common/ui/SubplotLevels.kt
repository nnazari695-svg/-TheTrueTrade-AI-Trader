package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.ChartType

/**
 * The columns of a subplot drawn as a dashed level across the panel rather than a line (an RSI's
 * 30/70 column): lines with one value on every candle, by name. ChartLib keeps levels in the
 * panel's range and gives a panel of one value a band around it, so no level or flat panel needs
 * a range of its own.
 */
internal fun subplotLevels(columns: Map<String, ChartType>, data: Map<String, List<Double?>>): Map<String, Double> =
    columns.mapNotNull { (name, type) ->
        if (type != ChartType.LINE) return@mapNotNull null
        data[name]?.constantWithoutGaps()?.let { name to it }
    }.toMap()

/** The one value of a column that has it on every candle; null with a gap or a second value. */
private fun List<Double?>.constantWithoutGaps(): Double? {
    if (isEmpty()) return null
    val first = this[0] ?: return null
    return first.takeIf { it.isFinite() && all { v -> v == first } }
}
