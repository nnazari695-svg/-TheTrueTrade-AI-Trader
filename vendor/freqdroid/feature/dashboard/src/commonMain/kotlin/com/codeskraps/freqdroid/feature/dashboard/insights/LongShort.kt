package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.bestAndWorstTrade
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs

/** What the closed trades of one side (long or short) came to. Null: nothing to say it from. */
internal data class SideStats(
    val count: Int,
    val wins: Int,
    val profit: Double,
    /** The average trade's profit in percent of its own stake. */
    val avgProfitPct: Double?,
    /** What the winners made over what the losers lost; null with no loser. */
    val profitFactor: Double?,
    val avgHeldMs: Long?,
    /** The trades that made the most and the least, as the Summary's and Performance's. */
    val best: Trade?,
    val worst: Trade?,
) {
    val winRatePct: Double? get() = if (count > 0) wins * 100.0 / count else null
}

/** [SideStats] of [trades], all of one side and in one currency. A win is a profit ratio of 0 or more, as `/profit` counts it. */
internal fun sideStats(trades: List<Trade>): SideStats {
    val lost = -trades.filter { it.profitAbs < 0.0 }.sumOf { it.profitAbs }
    val held = trades.mapNotNull { t ->
        val from = parseDateToEpochMs(t.openDate) ?: return@mapNotNull null
        val to = t.closeDate?.let(::parseDateToEpochMs) ?: return@mapNotNull null
        to - from
    }
    val bestAndWorst = bestAndWorstTrade(trades)
    return SideStats(
        count = trades.size,
        wins = trades.count { it.profitRatio >= 0.0 },
        profit = trades.sumOf { it.profitAbs },
        avgProfitPct = trades.takeIf { it.isNotEmpty() }?.let { all -> all.sumOf { it.profitRatio } * 100.0 / all.size },
        profitFactor = if (lost > 0.0) trades.filter { it.profitAbs > 0.0 }.sumOf { it.profitAbs } / lost else null,
        avgHeldMs = held.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size },
        best = bestAndWorst?.first,
        worst = bestAndWorst?.second,
    )
}

/** What one pair made on each side; null where it had no trade. */
internal data class PairSides(val pair: String, val long: Double?, val short: Double?) {
    val total: Double get() = (long ?: 0.0) + (short ?: 0.0)
}

/** Closed trades by side: [LongShortPage]. */
internal data class LongShort(
    val long: SideStats,
    val short: SideStats,
    /** Each side's profit added up, trade by trade; both from 0 at the first trade's open to the last one's close. Empty without trades on it. */
    val longLine: List<WalletChartPoint>,
    val shortLine: List<WalletChartPoint>,
    /** The most profitable first. */
    val pairs: List<PairSides>,
)

/** [closed] split into longs and shorts; they're all in one currency. */
internal fun longShort(closed: List<Trade>): LongShort {
    val (shorts, longs) = closed.partition { it.isShort }
    val from = closed.mapNotNull { parseDateToEpochMs(it.openDate) }.minOrNull()
    val to = closed.mapNotNull { t -> t.closeDate?.let(::parseDateToEpochMs) }.maxOrNull()
    fun line(trades: List<Trade>): List<WalletChartPoint> {
        val closes = trades.mapNotNull { t -> t.closeDate?.let(::parseDateToEpochMs)?.let { it to t.profitAbs } }.sortedBy { it.first }
        if (closes.isEmpty() || from == null || to == null) return emptyList()
        var sum = 0.0
        val steps = closes.map { (at, profit) ->
            sum += profit
            WalletChartPoint(at, sum)
        }
        return listOf(WalletChartPoint(from, 0.0)) + steps + WalletChartPoint(to, sum)
    }
    return LongShort(
        long = sideStats(longs),
        short = sideStats(shorts),
        longLine = line(longs),
        shortLine = line(shorts),
        pairs = closed.groupBy { it.pair }.map { (pair, trades) ->
            fun side(short: Boolean) = trades.filter { it.isShort == short }.takeIf { it.isNotEmpty() }?.sumOf { it.profitAbs }
            PairSides(pair, long = side(false), short = side(true))
        }.sortedByDescending { it.total }
    )
}
