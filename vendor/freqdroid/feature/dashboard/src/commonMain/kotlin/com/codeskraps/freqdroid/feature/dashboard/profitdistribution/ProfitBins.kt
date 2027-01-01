package com.codeskraps.freqdroid.feature.dashboard.profitdistribution

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * One bar of the profit distribution, from [start] to [end] in profit % or stake currency. [clipped]: it also holds
 * the outliers beyond the clipped range, so it's drawn faded.
 */
data class DistributionBin(
    val start: Double,
    val end: Double,
    val count: Int,
    val clipped: Boolean = false
) {
    val isProfit: Boolean get() = start >= 0.0
}

/**
 * [percents] (profit %, or profit in stake currency) in about [bins] bars of a "nice" width (1, 2, 2.5 or 5 × 10ⁿ), with an
 * edge on 0 so each bar is all profit or all loss, as FreqUI bins them (`binCount.ts`). Values
 * outside the [clipQuantile] … 1 − [clipQuantile] range go in the edge bars, so a few outliers
 * don't squash the rest. The last bar is closed on its upper edge.
 */
fun binProfits(percents: List<Double>, bins: Int, clipQuantile: Double = 0.01): List<DistributionBin> {
    if (percents.isEmpty()) return emptyList()
    val sorted = percents.sorted()
    var lower = quantile(sorted, clipQuantile)
    var upper = quantile(sorted, 1 - clipQuantile)
    if (upper <= lower) {
        lower = sorted.first()
        upper = sorted.last()
    }
    val range = (upper - lower).takeIf { it != 0.0 } ?: abs(lower).takeIf { it != 0.0 } ?: 1.0
    val step = niceStep(range / bins)
    // Rounded edges, so 0.1 * 3 is 0.3 and not 0.30000000000000004.
    val decimals = max(0, -floor(log10(step)).toInt() + 2)
    val scale = 10.0.pow(decimals)
    fun roundEdge(v: Double) = round(v * scale) / scale

    val firstEdge = floor(lower / step) * step
    val binCount = max(1, ceil((upper - firstEdge) / step - 1e-9).toInt())

    val counts = IntArray(binCount)
    val clipped = BooleanArray(binCount)
    for (value in sorted) {
        val idx = min(max(floor((value - firstEdge) / step + 1e-9).toInt(), 0), binCount - 1)
        counts[idx]++
        if (value < lower || value > upper) clipped[idx] = true
    }
    return List(binCount) { i ->
        DistributionBin(
            start = roundEdge(firstEdge + i * step),
            end = roundEdge(firstEdge + (i + 1) * step),
            count = counts[i],
            clipped = clipped[i]
        )
    }
}

/** The mean of the winning trades' profit (`> 0`), or null without one. */
fun averageWin(percents: List<Double>): Double? = percents.filter { it > 0 }.averageOrNull()

/** The mean of the losing trades' profit (`< 0`), or null without one. */
fun averageLoss(percents: List<Double>): Double? = percents.filter { it < 0 }.averageOrNull()

private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

/** Rounds outwards, so a small set (fewer than 1/q values) is never clipped. */
private fun quantile(sorted: List<Double>, q: Double): Double {
    val pos = (sorted.size - 1) * q
    return if (q < 0.5) sorted[floor(pos).toInt()] else sorted[ceil(pos).toInt()]
}

/** [raw] rounded to 1, 2, 2.5 or 5 × 10ⁿ. */
internal fun niceStep(raw: Double): Double {
    val exp = 10.0.pow(floor(log10(raw)))
    val f = raw / exp
    val nice = when {
        f < 1.5 -> 1.0
        f < 2.25 -> 2.0
        f < 3.75 -> 2.5
        f < 7.5 -> 5.0
        else -> 10.0
    }
    return nice * exp
}
