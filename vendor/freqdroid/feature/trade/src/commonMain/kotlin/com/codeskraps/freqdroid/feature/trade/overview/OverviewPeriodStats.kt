package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.withLive
import com.codeskraps.freqdroid.feature.common.ui.CumulativePoint
import com.codeskraps.freqdroid.feature.common.ui.cumulativePointsOf
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.math.sqrt

/**
 * Closed trades whose close date is at or after [cutoffMs] (0 = all), sorted ascending by close
 * date. [closed] must hold every closed trade of the bot, not a capped page, or the "All" stats
 * silently cover only the newest trades.
 */
internal fun closedTradesInPeriod(closed: List<Trade>, cutoffMs: Long): List<Trade> =
    closed
        .mapNotNull { t ->
            val ts = t.closeDate?.let { parseDateToEpochMs(it) } ?: return@mapNotNull null
            if (cutoffMs > 0L && ts < cutoffMs) null else t to ts
        }
        .sortedBy { it.second }
        .map { it.first }

/**
 * Where the Equity chart's x axis starts: the period's start ([cutoffMs], 0 = ALL), but never before
 * the bot's wallet history ([historyStartMs]), so a period longer than the history shows all of it
 * across the width instead of an empty stretch on the left. ALL starts at [firstPointMs].
 */
internal fun equityWindowStartMs(cutoffMs: Long, historyStartMs: Long?, firstPointMs: Long): Long =
    if (cutoffMs <= 0L) firstPointMs else maxOf(cutoffMs, historyStartMs ?: firstPointMs)

/**
 * The Equity chart's line over a period. FreqTrade records the wallet once a day, at midnight UTC, so
 * [history] (oldest first) has one point of the last day at most. The line starts at [cutoffMs] (0 = ALL),
 * where the one from the last point before it to the next crosses it, and ends at [live], the balance now.
 * Without an older point it starts at the history's first; a [live] older than the period or the
 * latest point is left out. Empty without history (a bot too old to record it) or anything in the period.
 */
internal fun equityPoints(history: List<WalletPoint>, cutoffMs: Long, live: WalletPoint?): List<WalletPoint> {
    val all = history.withLive(live)
    val inPeriod = all.filter { it.timestampMs >= cutoffMs }
    val next = inPeriod.firstOrNull() ?: return emptyList()
    val before = all.lastOrNull { it.timestampMs < cutoffMs }
    if (before == null || next.timestampMs == cutoffMs) return inPeriod
    val share = (cutoffMs - before.timestampMs).toDouble() / (next.timestampMs - before.timestampMs)
    return listOf(WalletPoint(cutoffMs, before.totalQuote + (next.totalQuote - before.totalQuote) * share)) + inPeriod
}

/**
 * Stats' cumulative line for the period's closed trades ([periodClosed]): a 0 at the earliest of
 * their open dates, then the running total, one point per trade ([cumulativePointsOf]). Empty with none.
 */
internal fun cumulativePoints(periodClosed: List<Trade>): List<CumulativePoint> = cumulativePointsOf(periodClosed)

/** Where the cumulative line would end with the open trades closed now; null with none open. */
internal fun openProjection(points: List<CumulativePoint>, open: List<Trade>): Double? =
    if (open.isEmpty()) null else (points.lastOrNull()?.cumProfit ?: 0.0) + open.sumOf { it.profitAbs }

internal data class OverviewPeriodStats(
    val total: Int,
    val wins: Int,
    val pnl: Double,
    val winRatePct: Double,
    /** Period PnL over FreqTrade's starting balance, in percent; null when that's unknown. */
    val roePct: Double?,
    /** The winning trades' profit over the losing trades' loss; null with no loss to divide by. */
    val profitFactor: Double?,
)

/**
 * The period's win rate, PnL and return, counted as FreqTrade's `/profit` counts them
 * (`_rpc_trade_statistics` in freqtrade/rpc/rpc.py): a closed trade with a profit ratio of 0 or
 * more is a win, and the return is the closed PnL over the starting balance
 * (`profit_closed_ratio`). The profit factor is the wins' profit over the losses' loss, null
 * when there's no loss (FreqTrade sends null then). On ALL they match Stats → Summary.
 */
internal fun computePeriodStats(periodTrades: List<Trade>, startingBalance: Double): OverviewPeriodStats {
    val total = periodTrades.size
    val wins = periodTrades.count { it.profitRatio >= 0.0 }
    val pnl = periodTrades.sumOf { it.profitAbs }
    val (winning, losing) = periodTrades.partition { it.profitRatio >= 0.0 }
    val loss = -losing.sumOf { it.profitAbs }
    return OverviewPeriodStats(
        total = total,
        wins = wins,
        pnl = pnl,
        winRatePct = if (total > 0) wins.toDouble() / total * 100.0 else 0.0,
        roePct = if (startingBalance > 0.0) pnl / startingBalance * 100.0 else null,
        profitFactor = if (loss != 0.0) winning.sumOf { it.profitAbs } / loss else null,
    )
}

internal data class TradeMetrics(
    val sharpe: Double,
    val sortino: Double,
    /** FreqTrade's `max_drawdown`, in percent. */
    val maxDrawdownPct: Double
)

private const val DAY_MS = 86_400_000L

/** FreqTrade's value for a ratio whose spread is 0 or undefined: "not optimal". */
private const val NOT_OPTIMAL = -100.0

/**
 * Sharpe, Sortino and max drawdown as FreqTrade's `/profit` works them out
 * (`calculate_sharpe`, `calculate_sortino` and `calculate_max_drawdown` in
 * freqtrade/data/metrics.py, called from `_rpc_trade_statistics`), over the period's range:
 * the closed trades in the period ([periodClosed]) and every open trade ([open]), as FreqTrade
 * does for a start date. On ALL they match Stats → Summary.
 *
 * - Each closed trade's return is its profit over [startingBalance].
 * - The days run from the open date of the range's first trade to that of its last (by trade
 *   id), whole days, at least 1. Sharpe and Sortino are 0 when they're the same moment.
 * - Sharpe: the returns' sum per day over their (population) standard deviation, × √365.
 *   Sortino: the same over the losing trades' standard deviation. Either is -100 when its
 *   deviation is 0 or there's none (Sortino with no losing trade).
 * - Drawdown: the closed trades by close date, the running total against its running peak
 *   (from 0); at the largest drop in coin, that drop over the starting balance plus the peak.
 *
 * Null with no closed trade in the period or no starting balance: nothing to show.
 */
internal fun computeTradeMetrics(
    periodClosed: List<Trade>,
    open: List<Trade>,
    startingBalance: Double
): TradeMetrics? {
    if (periodClosed.isEmpty() || startingBalance <= 0.0) return null

    val returns = periodClosed.map { it.profitAbs / startingBalance }
    val range = (periodClosed + open).sortedBy { it.tradeId }
    val firstMs = parseDateToEpochMs(range.first().openDate)
    val lastMs = parseDateToEpochMs(range.last().openDate)

    val sharpe: Double
    val sortino: Double
    if (firstMs == null || lastMs == null || firstMs == lastMs) {
        sharpe = 0.0
        sortino = 0.0
    } else {
        // Python's timedelta.days: whole days, rounded down.
        val days = maxOf(1L, (lastMs - firstMs).floorDiv(DAY_MS))
        val meanPerDay = returns.sum() / days
        sharpe = annualised(meanPerDay, populationStdDev(returns))
        sortino = annualised(
            meanPerDay,
            populationStdDev(periodClosed.filter { it.profitAbs < 0.0 }.map { it.profitAbs / startingBalance })
        )
    }

    return TradeMetrics(
        sharpe = sharpe,
        sortino = sortino,
        maxDrawdownPct = maxDrawdownRatio(periodClosed, startingBalance) * 100.0
    )
}

/** numpy's `np.std` (ddof 0); NaN for no values, as numpy gives. */
private fun populationStdDev(values: List<Double>): Double {
    if (values.isEmpty()) return Double.NaN
    val mean = values.average()
    return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
}

/** FreqTrade's `_calculate_annualized_ratio` with daily returns. */
private fun annualised(meanPerDay: Double, deviation: Double): Double =
    if (deviation != 0.0 && !deviation.isNaN()) meanPerDay / deviation * sqrt(365.0) else NOT_OPTIMAL

/**
 * FreqTrade's `relative_account_drawdown` (`calculate_max_drawdown`, absolute mode): the
 * relative drawdown at the point of the largest drop in coin, the first such point.
 */
private fun maxDrawdownRatio(closed: List<Trade>, startingBalance: Double): Double {
    val byClose = closed.sortedBy { t -> t.closeDate?.let { parseDateToEpochMs(it) } ?: Long.MIN_VALUE }
    var cumulative = 0.0
    var high = 0.0
    // The zero row FreqTrade puts first: no drop yet.
    var worstDrop = 0.0
    var relativeAtWorst = 0.0
    for (t in byClose) {
        cumulative += t.profitAbs
        high = maxOf(high, cumulative)
        val drop = cumulative - high
        if (drop < worstDrop) {
            worstDrop = drop
            relativeAtWorst = (high - cumulative) / (startingBalance + high)
        }
    }
    return relativeAtWorst
}

/**
 * What the filled open trades ([open]) would add up to if every one hit its stoploss now: each
 * trade's current profit ([Trade.profitAbs], fees and funding included as FreqTrade counts them)
 * moved by the price change from [Trade.currentRate] to its stop. The stop is
 * `currentRate × (1 + stoplossCurrentDistRatio)`, as FreqTrade's `stoploss_current_dist_ratio` is
 * `(stop_loss_abs - current_rate) / current_rate`. Negative is what the bot would lose against
 * its entries, positive is profit trailing stops have locked in.
 *
 * Trades still waiting for their entry, or without a current rate or stoploss distance, are
 * left out; null when none is left.
 */
internal fun stoplossOutcome(open: List<Trade>): Double? {
    val withStop = open.mapNotNull { trade ->
        val current = trade.currentRate
        val dist = trade.stoplossCurrentDistRatio
        if (trade.isPendingEntry || current == null || dist == null) null else Triple(trade, current, dist)
    }
    if (withStop.isEmpty()) return null
    return withStop.sumOf { (trade, current, dist) ->
        val stop = current * (1.0 + dist)
        val move = if (trade.isShort) current - stop else stop - current
        trade.profitAbs + trade.amount * move
    }
}
