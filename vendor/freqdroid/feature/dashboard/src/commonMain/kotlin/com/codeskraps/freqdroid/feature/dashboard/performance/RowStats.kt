package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeStreaks
import com.codeskraps.freqdroid.domain.model.ExitEfficiency
import com.codeskraps.freqdroid.domain.model.bestAndWorstTrade
import com.codeskraps.freqdroid.domain.model.exitEfficiency
import com.codeskraps.freqdroid.domain.model.tradeStreaks
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs

/** One Performance row's closed trades as the cache has them, for its screen ([PerformanceRowContent]). */
data class RowStats(
    val count: Int,
    val wins: Int,
    val longs: Int,
    val shorts: Int,
    val profitAbs: Double,
    /** The winning trades' profit and the losing trades' loss (0 or more), after fees. */
    val grossProfit: Double,
    val grossLoss: Double,
    /** The trades' mean profit ratio, in percent. */
    val avgProfitPct: Double,
    /** The trades that made the most and the least. */
    val best: Trade,
    val worst: Trade,
    /** Average time a winning / losing trade was held; null without one with both dates. */
    val avgHeldWinMs: Long?,
    val avgHeldLossMs: Long?,
    val streaks: TradeStreaks,
    /** Null when none of the row's trades has a price range. */
    val exits: ExitEfficiency?,
    /** The newest close date, as FreqTrade sends it. */
    val lastClose: String?,
) {
    val winRatePct: Double get() = wins * 100.0 / count
}

/**
 * What a row of [tab] is called for [trade], as FreqTrade's endpoint labels it: the pair, the
 * entry tag, the exit reason, or "enter exit" for Mix Tag, a missing tag or reason being "Other".
 */
fun rowLabel(tab: PerformanceTab, trade: Trade): String {
    val enter = trade.enterTag?.takeIf { it.isNotEmpty() } ?: "Other"
    val exit = trade.exitReason?.takeIf { it.isNotEmpty() } ?: "Other"
    return when (tab) {
        PerformanceTab.PERFORMANCE -> trade.pair
        PerformanceTab.ENTRIES -> enter
        PerformanceTab.EXITS -> exit
        PerformanceTab.MIX_TAG -> "$enter $exit"
    }
}

/**
 * The stats of [closed]'s trades labelled [label] on [tab]; null when the cache has none. A win
 * is a profit ratio of 0 or more, as `/profit` counts it.
 */
fun rowStats(closed: List<Trade>, tab: PerformanceTab, label: String): RowStats? {
    val trades = closed.filter { rowLabel(tab, it) == label }.sortedBy { it.closeDate.orEmpty() }
    val (best, worst) = bestAndWorstTrade(trades) ?: return null
    val (won, lost) = trades.partition { it.profitRatio >= 0.0 }
    fun avgHeld(of: List<Trade>): Long? {
        val held = of.mapNotNull { t ->
            val open = parseDateToEpochMs(t.openDate) ?: return@mapNotNull null
            val close = t.closeDate?.let { parseDateToEpochMs(it) } ?: return@mapNotNull null
            (close - open).coerceAtLeast(0L)
        }
        return if (held.isEmpty()) null else held.sum() / held.size
    }
    return RowStats(
        count = trades.size,
        wins = won.size,
        longs = trades.count { !it.isShort },
        shorts = trades.count { it.isShort },
        profitAbs = trades.sumOf { it.profitAbs },
        grossProfit = won.sumOf { it.profitAbs },
        grossLoss = 0.0 - lost.sumOf { it.profitAbs },
        avgProfitPct = trades.sumOf { it.profitRatio } / trades.size * 100.0,
        best = best,
        worst = worst,
        avgHeldWinMs = avgHeld(won),
        avgHeldLossMs = avgHeld(lost),
        streaks = tradeStreaks(trades),
        exits = exitEfficiency(trades),
        lastClose = trades.last().closeDate,
    )
}
