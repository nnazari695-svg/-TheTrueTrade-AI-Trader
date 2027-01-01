package com.codeskraps.freqdroid.feature.dashboard.insights

import kotlin.random.Random

/** Fewer closed trades than this say too little about the next ones. */
internal const val WHAT_IF_MIN_TRADES = 30
internal const val WHAT_IF_NEXT_TRADES = 100
private const val RUNS = 1_000

/** Where the runs are after one more trade each: the profit that 5, 25, 50, 75 and 95% of them are at or below. */
internal data class WhatIfStep(val p5: Double, val p25: Double, val p50: Double, val p75: Double, val p95: Double)

/** Many made-up runs of the next trades. [steps] starts at 0, before the first of them. */
internal data class WhatIf(
    val steps: List<WhatIfStep>,
    /** The share of runs that end above 0, in percent. */
    val endInProfitPct: Double,
    /** Half of the runs fall at least this far below their own peak on the way: 0 or above. */
    val typicalDrawdown: Double,
)

/**
 * [runs] runs of [next] trades, each trade's profit drawn at random from [profits] (a drawn one can
 * come again). Null with fewer than [WHAT_IF_MIN_TRADES]. The same [seed] gives the same runs, so
 * the chart doesn't change each time it's opened.
 */
internal fun whatIf(profits: List<Double>, next: Int = WHAT_IF_NEXT_TRADES, runs: Int = RUNS, seed: Int = 1): WhatIf? {
    if (profits.size < WHAT_IF_MIN_TRADES) return null
    val random = Random(seed)
    // totals[step][run]
    val totals = Array(next + 1) { DoubleArray(runs) }
    val drawdowns = DoubleArray(runs)
    for (run in 0 until runs) {
        var total = 0.0
        var peak = 0.0
        for (step in 1..next) {
            total += profits[random.nextInt(profits.size)]
            totals[step][run] = total
            peak = maxOf(peak, total)
            drawdowns[run] = maxOf(drawdowns[run], peak - total)
        }
    }
    val inProfit = totals[next].count { it > 0.0 }
    return WhatIf(
        steps = totals.map { at ->
            at.sort()
            WhatIfStep(at.at(0.05), at.at(0.25), at.at(0.5), at.at(0.75), at.at(0.95))
        },
        endInProfitPct = inProfit * 100.0 / runs,
        typicalDrawdown = drawdowns.also { it.sort() }.at(0.5),
    )
}

/** The value [share] of this sorted array is at or below. */
private fun DoubleArray.at(share: Double): Double = this[(share * (size - 1)).toInt()]
