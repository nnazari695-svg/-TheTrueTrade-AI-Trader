package com.codeskraps.freqdroid.feature.common.widget

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.common.util.bucketKeyAndLabel
import com.codeskraps.freqdroid.feature.common.util.buildProfitBuckets
import com.codeskraps.freqdroid.feature.common.util.todayUtcDateParts
import com.codeskraps.freqdroid.feature.common.util.totalsByCurrency
import kotlin.math.abs

/** What the user picked for a home-screen widget. */
sealed interface WidgetSelection {
    data object Summary : WidgetSelection
    data class OneBot(val botId: Long) : WidgetSelection
}

/** Why a widget's figures may be out of date. */
sealed interface WidgetProblem {
    data object Offline : WidgetProblem
    data object Unauthorized : WidgetProblem
    /** The bot is turned off in the app, so it isn't fetched. */
    data object TurnedOff : WidgetProblem
    /** The Summary with bots that don't answer. */
    data class SomeOffline(val online: Int, val total: Int) : WidgetProblem
}

/** What a home-screen widget shows, whatever draws it. */
sealed interface WidgetContent {
    /** Nothing picked yet. */
    data object Unconfigured : WidgetContent
    /** The picked bot was deleted. */
    data object MissingBot : WidgetContent
    /** The Summary with every bot turned off, or none added. */
    data object NoBots : WidgetContent

    /** No figures fetched yet. [botId] and [name] are null for the Summary. */
    data class NoData(val botId: Long?, val name: String?, val problem: WidgetProblem?) : WidgetContent

    /** [botId] and [name] are null for the Summary. Amounts are one per stake currency, never summed. */
    data class Figures(
        val botId: Long?,
        val name: String?,
        val isLive: Boolean,
        /** The bots the Summary counts; 1 for one bot. */
        val botCount: Int,
        val open: List<CurrencyAmount>,
        /** Open profit over the balance, as FreqTrade gives it; null for the Summary. */
        val openRatio: Double?,
        val openCount: Int,
        /** Null for the Summary, and when unlimited. */
        val maxOpen: Int?,
        /** Closed since 00:00 UTC, as Stats → Profit counts a day. Empty for a bot that's turned off: its trades aren't read. */
        val today: List<CurrencyAmount>,
        val balance: List<CurrencyAmount>,
        /** Null when nothing closed in the last [WIDGET_CHART_DAYS] days. */
        val chart: WidgetChart?,
        val rows: List<WidgetRow>,
        val problem: WidgetProblem?,
        /** When the oldest of the figures was fetched. */
        val updatedAtMs: Long,
    ) : WidgetContent
}

sealed interface WidgetChart {
    /** One bot: profit closed since [WIDGET_CHART_DAYS] days ago, adding up day by day from 0. */
    data class Line(val points: List<Double>) : WidgetChart
    /** The Summary: profit closed each day, oldest first, of the bots that stake [currency]. */
    data class Bars(val values: List<Double>, val currency: String) : WidgetChart
}

/** A line of the large widget: an open trade of one bot, or a bot of the Summary. */
data class WidgetRow(
    val botId: Long,
    val title: String,
    /** "Short", or "2/4" open trades. */
    val detail: String,
    val profit: CurrencyAmount,
    val ratio: Double?,
    /** The bot doesn't answer: its figures are old. */
    val isStale: Boolean,
)

const val WIDGET_CHART_DAYS = 30
private const val BAR_DAYS = 14

/** The first UTC day a widget's charts need closed trades from, "yyyy-MM-dd". */
fun widgetTradesSince(today: DateParts = todayUtcDateParts()): String =
    bucketKeyAndLabel(today, BucketPeriod.DAY, WIDGET_CHART_DAYS - 1).first

/** What the widgets are drawn from, all of it cached. */
data class WidgetData(
    val bots: List<Bot>,
    val stats: List<BotStats>,
    val openTrades: List<Trade> = emptyList(),
    /** At least the trades closed since [widgetTradesSince]. */
    val closedTrades: List<Trade> = emptyList(),
)

/**
 * What a widget with [selection] (null: none yet) shows.
 *
 * The Summary covers the enabled bots. With both live and dry-run ones it counts the live ones
 * only, so real money is never added to simulated money.
 */
fun widgetContent(
    selection: WidgetSelection?,
    data: WidgetData,
    today: DateParts = todayUtcDateParts(),
): WidgetContent =
    when (selection) {
        null -> WidgetContent.Unconfigured
        is WidgetSelection.OneBot -> {
            val bot = data.bots.firstOrNull { it.id == selection.botId }
            if (bot == null) WidgetContent.MissingBot
            else {
                val row = data.stats.firstOrNull { it.bot.id == bot.id }
                figures(listOfNotNull(row), bot, problemOf(bot, row), data, today)
            }
        }
        WidgetSelection.Summary -> {
            val enabled = data.bots.filter { it.isEnabled }.map { it.id }.toSet()
            val rows = data.stats.filter { it.bot.id in enabled }
            // A bot that never answered may be live: it counts as one that doesn't answer.
            val counted = if (rows.any { it.isLive }) rows.filter { it.isLive || it.updatedAtMs == null } else rows
            if (enabled.isEmpty()) WidgetContent.NoBots
            else figures(counted, bot = null, problem = summaryProblemOf(counted), data, today)
        }
    }

/** [bot] is null for the Summary. */
private fun figures(
    rows: List<BotStats>,
    bot: Bot?,
    problem: WidgetProblem?,
    data: WidgetData,
    today: DateParts,
): WidgetContent {
    // A bot that never sent its figures would count as zeros.
    val known = rows.filter { it.updatedAtMs != null }
    val updatedAtMs = known.mapNotNull { it.updatedAtMs }.minOrNull()
        ?: return WidgetContent.NoData(bot?.id, bot?.name, problem)

    // The currency most bots stake leads, and is the one charted.
    val main = known.groupingBy { it.stakeCurrency }.eachCount().maxBy { it.value }.key
    fun totals(amount: (BotStats) -> Double) =
        totalsByCurrency(known.sortedBy { it.stakeCurrency != main }, { it.stakeCurrency }, amount)

    val closedByBot = data.closedTrades.groupBy { it.botId }
    val daily = known.associate { row ->
        row.bot.id to buildProfitBuckets(
            closedByBot[row.bot.id].orEmpty(), BucketPeriod.DAY, WIDGET_CHART_DAYS, today
        ).map { it.profitAbs }
    }
    val single = known.singleOrNull()?.takeIf { bot != null }
    return WidgetContent.Figures(
        botId = bot?.id,
        name = bot?.name,
        isLive = known.all { it.isLive },
        botCount = rows.size,
        open = totals { it.openProfitAbs },
        openRatio = single?.openProfitRatio,
        openCount = known.sumOf { it.openCount },
        maxOpen = single?.maxCount?.takeIf { it > 0 },
        today = if (problem == WidgetProblem.TurnedOff) emptyList() else totals { daily.getValue(it.bot.id).last() },
        balance = totals { it.balance },
        chart = if (single != null) lineOf(daily.getValue(single.bot.id))
        else barsOf(known.filter { it.stakeCurrency == main }.map { daily.getValue(it.bot.id) }, main),
        rows = if (single != null) tradeRows(single, data.openTrades, isStale = problem != null) else known.map(::botRow),
        problem = problem,
        updatedAtMs = updatedAtMs,
    )
}

private fun lineOf(daily: List<Double>): WidgetChart.Line? =
    if (daily.all { it == 0.0 }) null else WidgetChart.Line(daily.runningFold(0.0) { sum, day -> sum + day })

private fun barsOf(perBot: List<List<Double>>, currency: String): WidgetChart.Bars? {
    val days = (WIDGET_CHART_DAYS - BAR_DAYS until WIDGET_CHART_DAYS).map { day -> perBot.sumOf { it[day] } }
    return if (days.all { it == 0.0 }) null else WidgetChart.Bars(days, currency)
}

/** The bot's open positions, the largest profit or loss first. */
private fun tradeRows(row: BotStats, openTrades: List<Trade>, isStale: Boolean): List<WidgetRow> =
    openTrades.filter { it.botId == row.bot.id && !it.isPendingEntry }
        .sortedByDescending { abs(it.profitAbs) }
        .map { trade ->
            WidgetRow(
                botId = row.bot.id,
                title = trade.pair.substringBefore('/'),
                detail = if (trade.isShort) "Short" else "",
                profit = CurrencyAmount(row.stakeCurrency, trade.profitAbs),
                ratio = trade.profitRatio,
                isStale = isStale,
            )
        }

private fun botRow(row: BotStats) = WidgetRow(
    botId = row.bot.id,
    title = row.bot.name,
    detail = if (row.maxCount > 0) "${row.openCount}/${row.maxCount}" else "${row.openCount}",
    profit = CurrencyAmount(row.stakeCurrency, row.openProfitAbs),
    ratio = row.openProfitRatio,
    isStale = row.status != BotStatus.ONLINE,
)

private fun problemOf(bot: Bot, row: BotStats?): WidgetProblem? = when {
    !bot.isEnabled -> WidgetProblem.TurnedOff
    bot.needsCredentials -> WidgetProblem.Unauthorized
    row == null -> null   // not asked yet
    else -> when (row.status) {
        BotStatus.ONLINE -> null
        BotStatus.OFFLINE -> WidgetProblem.Offline
        BotStatus.UNAUTHORIZED -> WidgetProblem.Unauthorized
    }
}

private fun summaryProblemOf(rows: List<BotStats>): WidgetProblem? {
    val online = rows.count { it.status == BotStatus.ONLINE }
    return if (online == rows.size) null else WidgetProblem.SomeOffline(online, rows.size)
}
