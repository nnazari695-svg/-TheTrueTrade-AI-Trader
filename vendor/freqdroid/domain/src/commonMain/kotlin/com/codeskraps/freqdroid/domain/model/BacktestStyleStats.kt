package com.codeskraps.freqdroid.domain.model

private const val DAY_MS = 86_400_000L
private const val MINUTE_MS = 60_000L

/**
 * The closed trades' days, as FreqTrade's backtest report counts them (`generate_daily_stats` in
 * freqtrade/optimize/optimize_reports): each UTC day from the first close to the last, a day
 * without a closed trade being a draw. [bestAbs] and [worstAbs] are the best and worst day's
 * profit in coin, [bestRatio] and [worstRatio] the best and worst day's summed profit ratios
 * (each can be another day). [avgAbs] and [avgRatio] are the same over all those days, draws
 * included. [bestStakeRatio] and [worstStakeRatio] are of the same days as [bestAbs] and [worstAbs]:
 * that day's profit over its trades' stakes, as Stats' Calendar has a day; [avgStakeRatio] is the
 * average of every day's, draws counting 0. [tradesPerDay] is the trades over the whole days from the first
 * trade's open to the last close (at least 1), as `trades_per_day` is over the backtest's days.
 */
data class DayStats(
    val winning: Int,
    val draw: Int,
    val losing: Int,
    val bestAbs: Double,
    val worstAbs: Double,
    val bestRatio: Double,
    val worstRatio: Double,
    val avgAbs: Double,
    val avgRatio: Double,
    val bestStakeRatio: Double,
    val worstStakeRatio: Double,
    val avgStakeRatio: Double,
    val tradesPerDay: Double
)

/** [closed]'s [DayStats]; null without a closed trade. A day is won or lost by its coin profit. */
fun dayStats(closed: List<Trade>): DayStats? {
    val dated = closed.mapNotNull { t ->
        val close = t.closeDate?.let { tradeTimeMs(it) } ?: return@mapNotNull null
        close to t
    }
    if (dated.isEmpty()) return null
    val byDay = dated.groupBy({ it.first.floorDiv(DAY_MS) }, { it.second })
    val first = byDay.keys.min()
    val last = byDay.keys.max()
    val abs = (first..last).map { day -> round10(byDay[day].orEmpty().sumOf { it.profitAbs }) }
    val ratio = (first..last).map { day -> byDay[day].orEmpty().sumOf { it.profitRatio } }
    val stakeRatio = (first..last).mapIndexed { i, day ->
        val staked = byDay[day].orEmpty().sumOf { it.stakeAmount }
        if (staked > 0.0) abs[i] / staked else 0.0
    }
    val firstOpen = dated.mapNotNull { tradeTimeMs(it.second.openDate) }.minOrNull() ?: dated.minOf { it.first }
    val lastClose = dated.maxOf { it.first }
    val days = ((lastClose - firstOpen).floorDiv(DAY_MS)).takeIf { it > 0 } ?: 1L
    return DayStats(
        winning = abs.count { it > 0.0 },
        draw = abs.count { it == 0.0 },
        losing = abs.count { it < 0.0 },
        bestAbs = abs.max(),
        worstAbs = abs.min(),
        bestRatio = ratio.max(),
        worstRatio = ratio.min(),
        avgAbs = abs.average(),
        avgRatio = ratio.average(),
        bestStakeRatio = stakeRatio[abs.indices.maxBy { abs[it] }],
        worstStakeRatio = stakeRatio[abs.indices.minBy { abs[it] }],
        avgStakeRatio = stakeRatio.average(),
        tradesPerDay = dated.size.toDouble() / days
    )
}

/** pandas' `.round(10)`, so a day whose trades cancel out is a draw and not 1e-15. */
private fun round10(value: Double): Double = kotlin.math.round(value * 1e10) / 1e10

/**
 * The shortest and longest winning and losing trade, in ms rounded to the minute, as the
 * backtest report's `winner_holding_min` … `loser_holding_max`: a winner is a profit ratio above
 * 0 and a loser below, a draw is neither. Null for a side without a trade.
 */
data class DurationRange(val shortestWin: Long?, val longestWin: Long?, val shortestLoss: Long?, val longestLoss: Long?)

fun durationRange(closed: List<Trade>): DurationRange {
    fun held(t: Trade): Long? {
        val open = tradeTimeMs(t.openDate) ?: return null
        val close = t.closeDate?.let { tradeTimeMs(it) } ?: return null
        return roundToMinute(close - open)
    }
    val wins = closed.filter { it.profitRatio > 0.0 }.mapNotNull(::held)
    val losses = closed.filter { it.profitRatio < 0.0 }.mapNotNull(::held)
    return DurationRange(wins.minOrNull(), wins.maxOrNull(), losses.minOrNull(), losses.maxOrNull())
}

private fun roundToMinute(ms: Long): Long = kotlin.math.round(ms.toDouble() / MINUTE_MS).toLong() * MINUTE_MS

/** A pair's closed trades: their profit in coin and over what they staked. */
data class PairResult(val pair: String, val profitAbs: Double, val profitRatio: Double, val trades: Int)

/**
 * The pair that made the least, as the backtest report's `worst_pair` (the lowest total profit in
 * coin), its profit over the trades' stakes; null with fewer than two pairs, as there.
 */
fun worstPair(closed: List<Trade>): PairResult? {
    val pairs = closed.groupBy { it.pair }
    if (pairs.size < 2) return null
    return pairs.map { (pair, trades) ->
        val staked = trades.sumOf { it.stakeAmount }
        val profit = trades.sumOf { it.profitAbs }
        PairResult(pair, profit, if (staked != 0.0) profit / staked else 0.0, trades.size)
    }.minBy { it.profitAbs }
}

/**
 * The closed trades that made the most and the least in coin; null without one. FreqTrade's
 * backtest report and FreqUI go by profit ratio, which ignores size: a small trade, or one that
 * never needed an add, beats one that made far more. Only with [oneCurrency] false, when amounts
 * can't be compared, is it by ratio.
 */
fun bestAndWorstTrade(closed: List<Trade>, oneCurrency: Boolean = true): Pair<Trade, Trade>? {
    if (closed.isEmpty()) return null
    val by: (Trade) -> Double = if (oneCurrency) { t -> t.profitAbs } else { t -> t.profitRatio }
    return closed.maxBy(by) to closed.minBy(by)
}
