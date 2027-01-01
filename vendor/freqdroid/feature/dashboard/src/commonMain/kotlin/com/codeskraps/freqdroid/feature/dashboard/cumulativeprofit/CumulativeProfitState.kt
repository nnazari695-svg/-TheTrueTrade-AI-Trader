package com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit

import com.codeskraps.freqdroid.domain.model.EdgeMetric
import com.codeskraps.freqdroid.feature.common.ui.CumulativePoint


data class CumulativeProfitState(
    /** A 0 when the first trade opened, then each closed trade's running total, oldest first. */
    val points: List<CumulativePoint> = emptyList(),
    /** Projected endpoint: last closed cumProfit + sum of open profitAbs. Null if no open trades. */
    val openProjection: Double? = null,
    /** Visible window into [points]: indices [windowStart, windowEnd] inclusive. */
    val windowStart: Int = 0,
    val windowEnd: Int = 0,
    /**
     * Each [EdgeMetric] at each of [points] (null at the first, and until [closedInScope] reaches
     * the window), over the trades before the Stats period too, so it doesn't start empty.
     */
    val edge: Map<EdgeMetric, List<Double?>> = emptyMap(),
    val edgeMetric: EdgeMetric = EdgeMetric.WIN_RATE,
    /** Per trade is in % of stake: the bots in view have different stake currencies. */
    val edgeInPercent: Boolean = false,
    /** The bots' one stake currency, for Per trade; blank with [edgeInPercent]. */
    val edgeCurrency: String = "",
    /** The closed trades in scope, the Stats period's or not: the Edge panel needs a window of them. */
    val closedInScope: Int = 0,
    val isLoading: Boolean = true
) {
    /**
     * [openProjection] while the window reaches the latest closed trade, else null: it steps on
     * from the last total, so after an older window's end it would join two unrelated points.
     */
    val visibleOpenProjection: Double?
        get() = openProjection.takeIf { points.isNotEmpty() && windowEnd >= points.lastIndex }
}
