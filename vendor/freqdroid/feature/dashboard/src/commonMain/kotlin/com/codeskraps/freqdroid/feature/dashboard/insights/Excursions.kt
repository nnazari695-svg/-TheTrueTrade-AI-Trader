package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.TradeExcursion
import kotlin.math.ceil

/** What the dots are placed by: the trade's worst point while it was open, or its best one. */
internal enum class ExcursionMode(val label: String) { WORST("Worst point"), BEST("Best point") }

/** [mode]'s move in percent, 0 or above: how far against the trade, or how far its way. */
internal fun TradeExcursion.movePct(mode: ExcursionMode): Double =
    (if (mode == ExcursionMode.WORST) adverse else favourable) * 100.0

internal val TradeExcursion.closedPct: Double get() = captured * 100.0

/**
 * The move, in percent, that 9 in 10 of the winners stayed within before closing ([ExcursionMode.WORST]),
 * or that 9 in 10 of the losers did ([ExcursionMode.BEST]); null with fewer than 10 of them.
 */
internal fun nineInTenWithin(excursions: List<TradeExcursion>, mode: ExcursionMode): Double? {
    val moves = excursions.filter { it.isWin == (mode == ExcursionMode.WORST) }.map { it.movePct(mode) }.sorted()
    return if (moves.size < 10) null else moves[ceil(moves.size * 0.9).toInt() - 1]
}
