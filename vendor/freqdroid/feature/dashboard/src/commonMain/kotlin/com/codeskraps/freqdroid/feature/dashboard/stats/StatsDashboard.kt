package com.codeskraps.freqdroid.feature.dashboard.stats

import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestReportLines
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.layout.Arrangement
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.excursion
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import androidx.compose.runtime.CompositionLocalProvider
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.BalancePieChart
import com.codeskraps.freqdroid.feature.common.ui.CumulativeProfitChart
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.StatsRowItem
import com.codeskraps.freqdroid.feature.common.ui.StatsScale
import com.codeskraps.freqdroid.feature.common.ui.signColor
import com.codeskraps.freqdroid.feature.common.ui.SummaryLine
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import com.codeskraps.freqdroid.feature.common.ui.botColor
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.elapsedTime
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.formatTotals
import com.codeskraps.freqdroid.feature.dashboard.balance.BalanceState
import com.codeskraps.freqdroid.feature.dashboard.balance.BalanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralState
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.SummaryTotals
import com.codeskraps.freqdroid.feature.dashboard.insights.CalendarPreview
import com.codeskraps.freqdroid.feature.dashboard.insights.ClosedTradesViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ExcursionChart
import com.codeskraps.freqdroid.feature.dashboard.insights.ExcursionMode
import com.codeskraps.freqdroid.feature.dashboard.insights.WHAT_IF_MIN_TRADES
import com.codeskraps.freqdroid.feature.dashboard.insights.WhatIfChart
import com.codeskraps.freqdroid.feature.dashboard.insights.rememberWhatIf
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.activeRows
import com.codeskraps.freqdroid.feature.dashboard.performance.label
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.AverageLegend
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.DistributionChart
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitBucketChart
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.label
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingBars
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingMode
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingViewModel
import com.codeskraps.freqdroid.feature.dashboard.timing.WEEKDAYS
import com.codeskraps.freqdroid.feature.dashboard.timing.hourAxisLabel
import com.codeskraps.freqdroid.feature.dashboard.timing.rememberTradeTiming
import com.codeskraps.freqdroid.feature.dashboard.timing.timingNote
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TRADES_LOG_MAX_INITIAL
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogChart
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogViewModel
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.initialTradeCount
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.BelowPeak
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.EquityAxisWidth
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.MinUnderwaterHeight
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.WalletHistoryViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.LongShortChart
import com.codeskraps.freqdroid.feature.dashboard.insights.AddsTrimsPreview
import com.codeskraps.freqdroid.feature.dashboard.insights.ScalingViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.addsTrims
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketPreview
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.RunMarketPreview
import com.codeskraps.freqdroid.feature.dashboard.insights.RunMarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.longShort

private val GridGap = 12.dp
private val CardPadding = 12.dp

/** How many rows of the Performance table its card shows. */
private const val PERFORMANCE_ROWS = 8

/**
 * Every stat at once, for a wide window: the key figures, then a card per stat in [columns]
 * ([statsGridRows]). A tap on a card opens its page ([onOpen]).
 *
 * The cards share the pages' ViewModels. They show the whole history whatever window a page's
 * range selector was left on (a card has no selector to tell), and all trades in the key figures
 * whatever Long / Short Summary was left on. A card syncs while it's on screen, so what's below
 * the fold isn't fetched; the bots' info and balance, which the key figures need, always are.
 */
@Composable
internal fun StatsDashboard(
    botId: Long?,
    /** The Stats period every card shows. */
    period: StatsPeriod,
    /** How many bots are in view, to say when the key figures miss some. */
    botCount: Int,
    columns: Int,
    /** A bot in view can short: there is a Long / Short card. */
    longShort: Boolean,
    /** A bot in view adds to or trims trades: there is an Adds / trims card. */
    addsTrims: Boolean,
    listState: LazyListState,
    onOpen: (StatsPage) -> Unit,
    modifier: Modifier = Modifier
) {
    val general = rememberViewModel<GeneralViewModel>()
    val balance = rememberViewModel<BalanceViewModel>()
    LaunchedEffect(botId) {
        general.setScope(botId)
        balance.setScope(botId)
    }
    LaunchedEffect(period) { general.setPeriod(period) }
    LifecycleResumeEffect(general, balance) {
        general.startAutoSync()
        balance.startAutoSync()
        onPauseOrDispose {
            general.stopAutoSync()
            balance.stopAutoSync()
        }
    }
    val generalState by general.state.collectAsState()
    val balanceState by balance.state.collectAsState()
    val backtest = LocalBacktest.current
    val rows = remember(columns, longShort, addsTrims) { statsGridRows(columns, longShort, addsTrims, balance = backtest == null) }

    CompositionLocalProvider(LocalStatsPeriod provides period) {
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp + LocalBottomBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(GridGap)
    ) {
        item(key = "figures") { KeyFigures(generalState, balanceState, botCount, columns, onOpen) }
        items(rows, key = { it.first().name }) { cards ->
            val height = cards.mapNotNull { it.height }.maxOrNull()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Cards as tall as their text: as tall as the taller one.
                    .then(if (height == null) Modifier.height(IntrinsicSize.Max) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(GridGap)
            ) {
                cards.forEach { card ->
                    val body = if (height == null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().height(height)
                    val cardModifier = Modifier.weight(card.weight).then(if (height == null) Modifier.fillMaxHeight() else Modifier)
                    val open = { onOpen(card.page) }
                    when (card) {
                        StatsCard.CUMULATIVE -> CumulativeCard(botId, open, cardModifier, body)
                        StatsCard.EQUITY -> EquityCard(botId, open, cardModifier, body)
                        StatsCard.PROFIT -> ProfitCard(botId, open, cardModifier, body)
                        StatsCard.DISTRIBUTION -> DistributionCard(botId, open, cardModifier, body)
                        StatsCard.BALANCE -> BalanceCard(balanceState, open, cardModifier, body)
                        StatsCard.TIME_HELD, StatsCard.HOUR_OPENED, StatsCard.WEEKDAY_OPENED ->
                            TimingCard(card, botId, open, cardModifier, body)
                        StatsCard.CALENDAR, StatsCard.WHAT_IF, StatsCard.BEST_WORST, StatsCard.LONG_SHORT ->
                            ClosedTradesCard(card, botId, open, cardModifier, body)
                        StatsCard.ADDS_TRIMS -> AddsTrimsCard(botId, open, cardModifier, body)
                        StatsCard.MARKET -> MarketCard(botId, open, cardModifier, body)
                        StatsCard.TRADES_LOG -> TradesLogCard(botId, open, cardModifier, body)
                        StatsCard.PERFORMANCE -> PerformanceCard(botId, open, cardModifier)
                        StatsCard.BOTS ->
                            if (backtest == null) BotsCard(generalState, open, cardModifier)
                            else DashboardCard("Backtest", open, cardModifier) { BacktestReportLines(backtest) }
                    }
                }
            }
        }
    }
    }
}

// ── The frame ──

/** A card of the grid: its title, [actions] and the enlarge mark, then [content]. All of it opens the page. */
@Composable
private fun DashboardCard(
    title: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Card(onClick = onOpen, modifier = modifier, colors = freqCardColors()) {
        Column(Modifier.padding(start = CardPadding, end = CardPadding, bottom = CardPadding)) {
            Row(
                // As tall as a chip with its touch margins, so titles line up along a row.
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                actions()
                Icon(
                    Icons.Default.OpenInFull,
                    contentDescription = "Open full size",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            content()
        }
    }
}

/** What a card shows instead of its chart while it loads, or with [message]. */
@Composable
private fun CardPlaceholder(message: String?, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (message == null) FreqDroidSpinner()
        else Text(message, style = MaterialTheme.typography.bodySmall, color = color, textAlign = TextAlign.Center)
    }
}

private const val NO_TRADES = "No closed trades"

// ── Key figures ──

private data class Figure(val label: String, val value: String, val note: String, val color: Color, val page: StatsPage)

@Composable
private fun KeyFigures(general: GeneralState, balance: BalanceState, botCount: Int, columns: Int, onOpen: (StatsPage) -> Unit) {
    val neutral = MaterialTheme.colorScheme.onSurface
    val isBacktest = LocalBacktest.current != null
    val infos = general.botInfos.map { it.second }
    val totals = remember(infos) { SummaryTotals(infos) }
    val known = infos.isNotEmpty() && !general.isLoading
    val closed = totals.wins + totals.losses > 0
    fun signColor(amounts: List<CurrencyAmount>) = when {
        amounts.all { it.amount >= 0 } -> ColorProfit
        amounts.all { it.amount < 0 } -> ColorLoss
        else -> neutral
    }
    val funds = balance.balances.filter { it.total > 0.0 }
    val change = funds.singleOrNull()?.startingCapitalRatio

    val figures = listOf(
        Figure(
            "Closed profit",
            if (known) totals.closedProfit.formatTotals() else "–",
            if (known) "${fmt2(totals.closedRatio * 100)}% per trade" else "",
            if (known) signColor(totals.closedProfit) else neutral,
            StatsPage.SUMMARY
        ),
        Figure(
            "Win rate",
            if (known && closed) "${fmt2(totals.winrate * 100)}%" else "–",
            if (known) "${totals.wins} won, ${totals.losses} lost" else "",
            neutral,
            StatsPage.SUMMARY
        ),
        Figure("Profit factor", if (known && totals.profitFactor != 0.0) fmt2(totals.profitFactor) else "–", "", neutral, StatsPage.SUMMARY),
        Figure(
            "Max drawdown",
            if (known) "${fmt2(totals.maxDrawdownPct)}%" else "–",
            if (known && infos.size > 1) "The worst bot's" else "",
            if (known && totals.maxDrawdownPct > 0) ColorLoss else neutral,
            StatsPage.SUMMARY
        ),
        Figure("Trades", if (known) totals.trades.toString() else "–", "", neutral, StatsPage.SUMMARY),
        Figure(
            if (isBacktest) "Final balance" else "Balance",
            if (funds.isNotEmpty()) funds.map { CurrencyAmount(it.stakeCurrency, it.total) }.formatTotals() else "–",
            change?.let { "${if (it >= 0) "+" else ""}${fmt2(it * 100)}% since the start" }.orEmpty(),
            neutral,
            if (isBacktest) StatsPage.EQUITY else StatsPage.BALANCE
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(GridGap)) {
        general.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        // Six in a row in three columns, three in two.
        figures.chunked(if (columns >= 3) 6 else 3).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GridGap)) {
                row.forEach { FigureCard(it, { onOpen(it.page) }, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        // A bot that has never answered has no profit to add, while its cached trades are in the charts.
        if (known && infos.size < botCount) {
            Text(
                "Profit, win rate, drawdown and trades are from ${infos.size} of $botCount bots: the rest haven't answered yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FigureCard(figure: Figure, onOpen: () -> Unit, modifier: Modifier) {
    Card(onClick = onOpen, modifier = modifier, colors = freqCardColors()) {
        Column(Modifier.padding(CardPadding)) {
            Text(figure.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(
                figure.value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = figure.color,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (figure.note.isNotEmpty()) {
                Text(figure.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── The cards ──

@Composable
private fun CumulativeCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<CumulativeProfitViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    DashboardCard("Cumulative profit", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.points.isEmpty() -> CardPlaceholder(NO_TRADES, body)
            else -> CumulativeProfitChart(points = state.points, openProjection = state.openProjection, modifier = body)
        }
    }
}

@Composable
private fun EquityCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<WalletHistoryViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val seedColor = MaterialTheme.colorScheme.primary
    LifecycleResumeEffect(seedColor) {
        model.startAutoSync(seedColor)
        onPauseOrDispose { model.stopAutoSync() }
    }
    val state by model.state.collectAsState()
    DashboardCard("Equity", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.error != null -> CardPlaceholder(state.error, body, MaterialTheme.colorScheme.error)
            state.series.isEmpty() -> CardPlaceholder(
                state.unsupportedReason?.let { "$it: ${state.unsupportedBots.joinToString(", ")}" } ?: "No wallet history yet",
                body
            )
            else -> Column(body) {
                // The whole history, or the Stats period's stretch of it.
                val windowed = LocalStatsPeriod.current != StatsPeriod.All
                WalletHistoryChart(
                    series = state.series,
                    captureStartMs = state.captureStartMs,
                    stakeCurrency = state.stakeCurrency,
                    windowStartMs = if (windowed) state.windowStartMs else null,
                    windowEndMs = if (windowed) state.windowEndMs else null,
                    minLeft = EquityAxisWidth,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
                val from = (if (windowed) state.windowStartMs else null) ?: state.timestamps.firstOrNull()
                val to = (if (windowed) state.windowEndMs else null) ?: state.endMs
                if (from != null && to != null) {
                    BelowPeak(state.series, from, to, Modifier.fillMaxWidth().height(MinUnderwaterHeight))
                }
            }
        }
    }
}

@Composable
private fun ProfitCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<ProfitOverTimeViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    LifecycleResumeEffect(model) {
        model.startAutoSync()
        onPauseOrDispose { model.stopAutoSync() }
    }
    val state by model.state.collectAsState()
    DashboardCard(
        title = "Profit",
        onOpen = onOpen,
        modifier = modifier,
        actions = {
            BucketPeriod.entries.forEach { period ->
                SelectorChip(text = period.label, selected = state.period == period, onClick = { model.setPeriod(period) })
            }
        }
    ) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            !state.hasTrades -> CardPlaceholder(NO_TRADES, body)
            else -> ProfitBucketChart(state, body)
        }
    }
}

@Composable
private fun DistributionCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<ProfitDistributionViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    DashboardCard("Distribution", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.bins.all { it.count == 0 } -> CardPlaceholder(NO_TRADES, body)
            else -> Column(body) {
                DistributionChart(state.bins, state.averageWin, state.averageLoss, state.mode, Modifier.fillMaxWidth().weight(1f))
                AverageLegend(state.averageWin, state.averageLoss, state.mode)
            }
        }
    }
}

@Composable
private fun BalanceCard(state: BalanceState, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val balances = state.balances.filter { b -> b.currencies.any { it.estStake > 0.0 } }
    DashboardCard("Balance", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.error != null -> CardPlaceholder(state.error, body, MaterialTheme.colorScheme.error)
            balances.isEmpty() -> CardPlaceholder("No balance", body)
            // Bots with different stake currencies get a pie each: their totals can't be summed.
            else -> Column(body, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                balances.forEach { balance ->
                    BalancePieChart(
                        currencies = balance.currencies.filter { it.estStake > 0.0 },
                        stakeCurrency = balance.stakeCurrency,
                        inOpenOrders = state.openOrderStake[balance.stakeCurrency.trim()] ?: 0.0,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
        }
    }
}

/** One of Timing's three charts. Its Long / Short and Avg %, picked on the page, are in the title. */
@Composable
private fun TimingCard(card: StatsCard, botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<TimingViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    val zone = rememberDisplayTimeZone()
    val timing = rememberTradeTiming(state.trades, zone)
    val title = when (card) {
        StatsCard.TIME_HELD -> "By time held"
        StatsCard.HOUR_OPENED -> "By hour opened${zone.timingNote}"
        else -> "By weekday opened${zone.timingNote}"
    }
    val side = when (state.direction.takeIf { state.hasShorts }) {
        TradeDirection.LONG -> " · Long"
        TradeDirection.SHORT -> " · Short"
        else -> ""
    }
    val average = if (state.mode == TimingMode.AVERAGE) " · ${state.mode.label}" else ""
    DashboardCard(title + side + average, onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.trades.isEmpty() -> CardPlaceholder(NO_TRADES, body)
            card == StatsCard.HOUR_OPENED -> TimingBars(timing.byHour, ::hourAxisLabel, body, mode = state.mode)
            card == StatsCard.WEEKDAY_OPENED -> TimingBars(timing.byWeekday, { WEEKDAYS[it] }, body, mode = state.mode)
            timing.byHeld.isEmpty() -> CardPlaceholder("No close times", body)
            else -> TimingBars(timing.byHeld, { timing.heldLabels[it] }, body, mode = state.mode)
        }
    }
}

/** Calendar's current month, What if's fan, Best / worst's dots, or Long / Short's lines. */
@Composable
private fun ClosedTradesCard(card: StatsCard, botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<ClosedTradesViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    val currency = if (state.currencies.size > 1) " · ${state.currency}" else ""
    DashboardCard(card.page.label + currency, onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.trades.isEmpty() -> CardPlaceholder(NO_TRADES, body)
            card == StatsCard.CALENDAR -> CalendarPreview(state.trades, body)
            card == StatsCard.LONG_SHORT -> LongShortChart(remember(state.trades) { longShort(state.trades) }, state.currency, body)
            card == StatsCard.WHAT_IF -> {
                val result = rememberWhatIf(state.trades)
                when {
                    state.trades.size < WHAT_IF_MIN_TRADES -> CardPlaceholder("Needs $WHAT_IF_MIN_TRADES closed trades", body)
                    result == null -> CardPlaceholder(null, body)
                    else -> WhatIfChart(result, body)
                }
            }
            else -> {
                val excursions = remember(state.trades) { state.trades.mapNotNull { it.excursion() } }
                if (excursions.isEmpty()) CardPlaceholder("No highest and lowest prices", body)
                else ExcursionChart(excursions, ExcursionMode.WORST, selected = null, onSelect = null, body)
            }
        }
    }
}

/** Adds / trims' profit by number of entries. */
@Composable
private fun AddsTrimsCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<ClosedTradesViewModel>()
    val scaling = rememberViewModel<ScalingViewModel>()
    LaunchedEffect(botId) {
        model.setScope(botId)
        scaling.setScope(botId)
    }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    val scalingState by scaling.state.collectAsState()
    val currency = if (state.currencies.size > 1) " · ${state.currency}" else ""
    DashboardCard(StatsPage.ADDS_TRIMS.label + currency, onOpen, modifier) {
        val stats = remember(state.trades, scalingState.fills, scalingState.maxAdds) {
            addsTrims(state.trades, scalingState.fills, scalingState.maxAdds)
        }
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.trades.isEmpty() -> CardPlaceholder(NO_TRADES, body)
            stats.count == 0 -> CardPlaceholder("No orders cached", body)
            else -> AddsTrimsPreview(stats, body)
        }
    }
}

/** Market's first table: the pairs traded against the bot. */
@Composable
private fun MarketCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<MarketViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    LifecycleResumeEffect(model) {
        model.startAutoSync()
        onPauseOrDispose { model.stopAutoSync() }
    }
    val state by model.state.collectAsState()
    val run = if (LocalBacktest.current == null) null else rememberViewModel<RunMarketViewModel>()
    StatsPeriodEffect { run?.setPeriod(it) }
    val charts = run?.let { it.state.collectAsState().value }
    // The charts are the whole market's, whatever the trades' currency.
    val currency = if (state.currencies.size > 1 && charts?.hasMarket != true) " · ${state.currency}" else ""
    DashboardCard(StatsPage.MARKET.label + currency, onOpen, modifier) {
        val market = state.market
        when {
            charts?.hasMarket == true -> RunMarketPreview(charts, body)
            state.isLoading || (market == null && charts?.isLoading == true) -> CardPlaceholder(null, body)
            market == null -> CardPlaceholder("No trades", body)
            else -> MarketPreview(market, state, body)
        }
    }
}

/** The latest trades, as many as the page opens on; the page's own window is left alone. */
@Composable
private fun TradesLogCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier, body: Modifier) {
    val model = rememberViewModel<TradesLogViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    val state by model.state.collectAsState()
    val density = LocalDensity.current
    var fitting by remember { mutableIntStateOf(TRADES_LOG_MAX_INITIAL) }
    val count = minOf(fitting, state.entries.size)
    DashboardCard(if (count > 0) "Trades log · last $count" else "Trades log", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, body)
            state.entries.isEmpty() -> CardPlaceholder(NO_TRADES, body)
            else -> TradesLogChart(
                state = state.copy(windowStart = state.entries.size - count, windowEnd = state.entries.lastIndex),
                modifier = body.onSizeChanged { size ->
                    // Less the chart's axis, as on the page.
                    fitting = initialTradeCount(with(density) { size.width.toDp().value } - 60f)
                }
            )
        }
    }
}

/** The first rows of the Performance tab last looked at. */
@Composable
private fun PerformanceCard(botId: Long?, onOpen: () -> Unit, modifier: Modifier) {
    val model = rememberViewModel<PerformanceViewModel>()
    LaunchedEffect(botId) { model.setScope(botId) }
    StatsPeriodEffect { model.setPeriod(it) }
    LifecycleResumeEffect(model) {
        model.startAutoSync()
        onPauseOrDispose { model.stopAutoSync() }
    }
    val state by model.state.collectAsState()
    val (rows, labelHeader) = state.activeRows
    val title = "Performance · ${state.activeTab.label}" + if (state.currencies.size > 1) " · ${state.currency}" else ""
    val placeholder = Modifier.fillMaxWidth().height(160.dp)
    DashboardCard(title, onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, placeholder)
            state.error != null -> CardPlaceholder(state.error, placeholder, MaterialTheme.colorScheme.error)
            rows.isEmpty() -> CardPlaceholder("No data", placeholder)
            else -> {
                StatsRowItem(label = labelHeader, profitPct = "Profit %", profitAbs = "Profit", count = "Count", isHeader = true)
                HorizontalDivider()
                val scale = remember(rows) { StatsScale(rows) }
                rows.take(PERFORMANCE_ROWS).forEach { row ->
                    StatsRowItem(
                        label = row.label,
                        labelIsPair = state.activeTab == PerformanceTab.PERFORMANCE,
                        profitPct = fmt2(row.profitPct),
                        profitAbs = fmtAmount2(row.profitAbs),
                        count = row.count.toString(),
                        profitColor = signColor(row.profitAbs),
                        pctColor = signColor(row.profitPct),
                        bar = scale.barOf(row)
                    )
                }
                if (rows.size > PERFORMANCE_ROWS) {
                    Text(
                        "+${rows.size - PERFORMANCE_ROWS} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

/** What each bot runs; with one bot, its dates and volume too. */
@Composable
private fun BotsCard(state: GeneralState, onOpen: () -> Unit, modifier: Modifier) {
    val placeholder = Modifier.fillMaxWidth().height(160.dp)
    DashboardCard(if (state.botInfos.size > 1) "Bots" else "Bot", onOpen, modifier) {
        when {
            state.isLoading -> CardPlaceholder(null, placeholder)
            state.botInfos.isEmpty() -> CardPlaceholder(state.error ?: "No enabled bots", placeholder)
            else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.botInfos.forEachIndexed { i, (bot, info) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    BotLines(bot, info, detailed = state.botInfos.size == 1)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.BotLines(bot: Bot, info: BotGeneralInfo, detailed: Boolean) {
    val zone = rememberDisplayTimeZone()
    Text(
        bot.name,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = botColor(bot.color),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    val status = listOf(
        info.botState.replace('_', ' ').replaceFirstChar { it.uppercase() },
        if (info.isLive) "Live" else "Dry run"
    ).filter { it.isNotBlank() }.joinToString(" · ")
    SummaryLine("State", status)
    if (info.strategy.isNotBlank()) SummaryLine("Strategy", info.strategy)
    if (!detailed) return
    if (info.exchange.isNotBlank()) {
        SummaryLine("Exchange", listOf(info.exchange, info.tradingMode).filter { it.isNotBlank() }.joinToString(" · "))
    }
    if (info.stakeAmount.isNotBlank()) SummaryLine("Stake", "${maskAmount(info.stakeAmount)} ${info.stakeCurrency}".trim())
    SummaryLine("Max open trades", if (info.maxOpenTrades == -1) "∞" else info.maxOpenTrades.toString())
    if (info.avgDuration.isNotBlank()) SummaryLine("Avg duration", info.avgDuration)
    if (info.tradingVolume > 0) SummaryLine("Trading volume", "${fmtAmount2(info.tradingVolume)} ${info.stakeCurrency}".trim())
    if (info.botStartDate.isNotBlank()) SummaryLine("Started", formatBotTime(info.botStartDate, zone))
    elapsedTime(info.botStartDate)?.let { SummaryLine("Trading for", it) }
    if (info.latestTradeDate.isNotBlank()) SummaryLine("Last trade opened", formatBotTime(info.latestTradeDate, zone))
    if (info.freqtradeVersion.isNotBlank()) SummaryLine("FreqTrade", info.freqtradeVersion)
}
