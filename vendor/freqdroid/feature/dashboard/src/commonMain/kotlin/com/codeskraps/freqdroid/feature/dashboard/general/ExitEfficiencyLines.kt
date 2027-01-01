package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.ExitEfficiency
import com.codeskraps.freqdroid.feature.common.ui.fmt2

/**
 * The Summary card's and a Performance row sheet's exit efficiency lines (label, value), each
 * only when there's something to say: "Winners kept" "61.70% of their best move", and
 * "Winners dipped / Losers ran" "-1.80% / +0.90%" with "–" for a side with no trade.
 */
internal fun exitEfficiencyLines(e: ExitEfficiency): List<Pair<String, String>> = buildList {
    e.winnersKeptPct?.let { add("Winners kept" to "${fmt2(it)}% of their best move") }
    if (e.winnersDipPct != null || e.losersRanPct != null) {
        val dip = e.winnersDipPct?.let { "${fmt2(it)}%" } ?: "–"
        val ran = e.losersRanPct?.let { "+${fmt2(it)}%" } ?: "–"
        add("Winners dipped / Losers ran" to "$dip / $ran")
    }
}
