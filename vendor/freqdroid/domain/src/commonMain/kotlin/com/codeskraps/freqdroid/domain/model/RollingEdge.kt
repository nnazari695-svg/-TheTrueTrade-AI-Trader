package com.codeskraps.freqdroid.domain.model

/** How many closed trades each point of the Cumulative page's Edge panel looks back over. */
const val EDGE_WINDOW = 30

/** What the Edge panel plots over each [EDGE_WINDOW] trades, and where it breaks even. */
enum class EdgeMetric(val breakEven: Double) {
    /** The share that won, in percent: a profit ratio of 0 or more, as `/profit` counts a win. */
    WIN_RATE(50.0),

    /** Gross profit over gross loss; none while the trades lost nothing. */
    PROFIT_FACTOR(1.0),

    /** The average profit per trade, in the stake currency, or in % of stake ([rollingEdge]'s `inPercent`). */
    PER_TRADE(0.0)
}

/**
 * For each of [closed] (closed trades in close order), [metric] over it and the [window] − 1
 * trades before it; null for the first [window] − 1, which have too few behind them. [PER_TRADE]
 * averages the profit in % of stake when [inPercent] (bots in different stake currencies), else in
 * the stake currency.
 */
fun rollingEdge(
    closed: List<Trade>,
    metric: EdgeMetric,
    inPercent: Boolean = false,
    window: Int = EDGE_WINDOW
): List<Double?> = closed.indices.map { i ->
    if (i < window - 1) return@map null
    val last = closed.subList(i - window + 1, i + 1)
    when (metric) {
        EdgeMetric.WIN_RATE -> last.count { it.profitRatio >= 0.0 } * 100.0 / window
        EdgeMetric.PROFIT_FACTOR -> {
            val (won, lost) = last.partition { it.profitRatio >= 0.0 }
            val loss = -lost.sumOf { it.profitAbs }
            if (loss > 0.0) won.sumOf { it.profitAbs } / loss else null
        }
        EdgeMetric.PER_TRADE -> last.sumOf { if (inPercent) it.profitRatio * 100.0 else it.profitAbs } / window
    }
}
