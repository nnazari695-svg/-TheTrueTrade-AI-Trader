package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.periodProfitStats
import com.codeskraps.freqdroid.domain.model.thinned
import com.codeskraps.freqdroid.domain.model.tradeTimeMs

private const val DAY_MS = 86_400_000L

/** Points in a growth line: more than a chart has pixels for. */
private const val LINE_POINTS = 800

/**
 * One side of a comparison: a backtest, or a bot's real trades.
 *
 * @property info its own figures for all of it, FreqTrade's.
 * @property startingBalance 0 when it isn't known (a bot that hasn't sent it).
 * @property fromMs when it started trading, epoch ms.
 * @property toMs when it ended; now for a bot.
 */
class Compared(
    val info: BotGeneralInfo,
    trades: List<Trade>,
    val startingBalance: Double,
    val fromMs: Long,
    val toMs: Long
) {
    /** The closed trades by when they closed: open ones are a bot's only, and say nothing yet. */
    internal val closed: List<Pair<Long, Trade>> = trades.filter { !it.isOpen }
        .mapNotNull { t -> t.closeDate?.let(::tradeTimeMs)?.let { it to t } }
        .sortedBy { it.first }

    /** All of them by when they opened, a bot's open ones too; not an entry that hasn't filled. */
    internal val opened: List<Pair<Long, Trade>> by lazy {
        trades.filter { !it.isPendingEntry }.mapNotNull { t -> tradeTimeMs(t.openDate)?.let { it to t } }.sortedBy { it.first }
    }
}

/**
 * What a [Compared] did in the days compared.
 *
 * @property info its figures there.
 * @property balance what it had when they began, which every percentage is of; 0 when it isn't known.
 * @property growth its closed profit in percent of [balance], from 0 at the first day; empty without a [balance].
 * @property bestDay the best UTC day's closed profit, in percent of [balance]; null without one.
 */
class ComparedFigures(
    val info: BotGeneralInfo,
    val closedTrades: Int,
    val balance: Double,
    val growth: List<WalletPoint>,
    val bestDay: Double?,
    val worstDay: Double?
)

/**
 * [days]' figures, or everything's when null. All of it keeps FreqTrade's own; days are worked out from
 * the trades that closed in them, on the balance they began with, so a run that had already grown tenfold
 * doesn't look ten times better than one that had just started.
 */
fun Compared.over(days: PeriodWindow?): ComparedFigures {
    val within = if (days == null) closed else closed.filter { it.first in days }
    val before = if (days == null) 0.0 else closed.sumOf { (at, trade) -> if (at < days.fromMs) trade.profitAbs else 0.0 }
    val balance = if (startingBalance > 0.0) (startingBalance + before).coerceAtLeast(0.0) else 0.0
    val from = days?.fromMs ?: fromMs
    val to = days?.toMs ?: toMs
    val figures = if (days == null) info else periodProfitStats(
        info = info.copy(longInfo = null, shortInfo = null),
        window = days,
        trades = within.map { it.second },
        // Only for the volume and the best pair's return, which aren't compared.
        fills = emptyList(),
        startingBalance = balance,
        span = from..to
    )
    val byDay = within.groupBy({ it.first.floorDiv(DAY_MS) }, { it.second.profitAbs }).mapValues { (_, profits) -> profits.sum() }
    return ComparedFigures(
        info = figures,
        closedTrades = within.size,
        balance = balance,
        growth = if (balance > 0.0) growth(within, balance, from, to) else emptyList(),
        bestDay = byDay.values.maxOrNull()?.takeIf { balance > 0.0 }?.let { it / balance * 100.0 },
        worstDay = byDay.values.minOrNull()?.takeIf { balance > 0.0 }?.let { it / balance * 100.0 }
    )
}

private fun growth(closed: List<Pair<Long, Trade>>, balance: Double, fromMs: Long, toMs: Long): List<WalletPoint> {
    var profit = 0.0
    val points = buildList {
        add(WalletPoint(fromMs, 0.0))
        closed.forEach { (at, trade) ->
            profit += trade.profitAbs
            add(WalletPoint(at, profit / balance * 100.0))
        }
        // It kept what it had until the end.
        if (last().timestampMs < toMs) add(WalletPoint(toMs, profit / balance * 100.0))
    }
    return points.thinned(LINE_POINTS)
}

/** The stretch all of these cover; null when it's under a day. */
fun List<Compared>.sharedDays(): PeriodWindow? {
    if (isEmpty()) return null
    val from = maxOf { it.fromMs }
    val to = minOf { it.toMs }
    return if (to - from >= DAY_MS) PeriodWindow(from, to) else null
}

/** Whether these cover the same dates, give or take a day, so there's nothing to line up. */
fun List<Compared>.coverTheSameDays(): Boolean =
    isEmpty() || (maxOf { it.fromMs } - minOf { it.fromMs } < DAY_MS && maxOf { it.toMs } - minOf { it.toMs } < DAY_MS)
