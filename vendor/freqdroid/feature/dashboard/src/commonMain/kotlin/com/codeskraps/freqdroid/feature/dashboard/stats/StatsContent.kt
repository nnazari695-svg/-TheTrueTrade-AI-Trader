package com.codeskraps.freqdroid.feature.dashboard.stats

import com.codeskraps.freqdroid.feature.dashboard.general.windowLabel
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.feature.dashboard.backtest.endingAt
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import com.codeskraps.freqdroid.feature.dashboard.performance.pairRowRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlin.math.roundToInt
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import androidx.compose.foundation.layout.Spacer
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import org.koin.compose.koinInject
import com.codeskraps.freqdroid.feature.common.navigation.LocalPanesFit
import com.codeskraps.freqdroid.feature.common.navigation.LocalTabVisit
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.BotFilterRow
import com.codeskraps.freqdroid.feature.common.ui.TabChipRow
import com.codeskraps.freqdroid.feature.common.ui.TabPager
import com.codeskraps.freqdroid.feature.common.ui.TrackPage
import com.codeskraps.freqdroid.feature.dashboard.balance.BalancePage
import com.codeskraps.freqdroid.feature.dashboard.chart.runPairs
import com.codeskraps.freqdroid.feature.dashboard.balance.BalanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitPage
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.SummaryPage
import com.codeskraps.freqdroid.feature.dashboard.insights.CalendarPage
import com.codeskraps.freqdroid.feature.dashboard.insights.ClosedTradesViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ExcursionsPage
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketPage
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.RunMarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.WhatIfPage
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformancePage
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionPage
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimePage
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.feature.dashboard.scope.rememberEnabledBots
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingPage
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingViewModel
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogPage
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogViewModel
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.WalletHistoryPage
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.WalletHistoryViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.collectAsState
import com.codeskraps.freqdroid.feature.dashboard.insights.CanShortViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.LongShortPage
import com.codeskraps.freqdroid.feature.dashboard.insights.AddsTrimsPage
import com.codeskraps.freqdroid.feature.dashboard.insights.ScalingViewModel

/** The grid's usage-stats page. */
internal const val STATS_DASHBOARD_PAGE = "stats/dashboard"

/** The Stats tab's chips. [page] is the usage-stats page (a stable path; see `AppRoute.page`). */
enum class StatsPage(val label: String, val page: String) {
    SUMMARY("Summary", "stats/summary"),
    PROFIT("Profit", "stats/profit"),
    CALENDAR("Calendar", "stats/calendar"),
    CUMULATIVE("Cumulative", "stats/cumulative"),
    EQUITY("Equity", "stats/equity"),
    BALANCE("Balance", "stats/balance"),
    DISTRIBUTION("Distribution", "stats/distribution"),
    BEST_WORST("Best / worst", "stats/best-worst"),
    TIMING("Timing", "stats/timing"),
    MARKET("Market", "stats/market"),
    WHAT_IF("What if", "stats/what-if"),
    TRADES_LOG("Trades log", "stats/trades-log"),
    PERFORMANCE("Performance", "stats/performance"),
    /** Only when a bot in view can short ([statsPages]). */
    LONG_SHORT("Long / Short", "stats/long-short"),
    /** Only when a bot in view adds to or trims its trades ([statsPages]). */
    ADDS_TRIMS("Adds / trims", "stats/adds-trims")
}

/**
 * The pages there are. [canShort] or [scales] null: not known yet, so a Long / Short or Adds / trims
 * left open stays, rather than another page showing for a moment. A backtest has no [balance] page:
 * its wallet is Equity's.
 */
internal fun statsPages(canShort: Boolean?, scales: Boolean?, saved: StatsPage, balance: Boolean = true): List<StatsPage> {
    val longShort = canShort ?: (saved == StatsPage.LONG_SHORT)
    val addsTrims = scales ?: (saved == StatsPage.ADDS_TRIMS)
    return StatsPage.entries.filter {
        when (it) {
            StatsPage.LONG_SHORT -> longShort
            StatsPage.ADDS_TRIMS -> addsTrims
            StatsPage.BALANCE -> balance
            else -> true
        }
    }
}

/**
 * The Stats tab, for all bots or one (the bot pills on top). With room for two columns
 * ([statsGridColumns]) it's a grid of cards ([StatsDashboard]), and a card opens its page full size
 * ([StatsPages] with a way back); in a narrower window there's only the pages, a chip per page.
 * Each page is the old drawer screen's content, its ViewModel filtered with `setScope`.
 *
 * An opened backtest's too ([LocalBacktest], in a `BacktestSession`): the same grid and pages over
 * its trades, on a screen with a bar.
 */
@Composable
fun StatsContent() {
    val backtest = LocalBacktest.current
    val navigator = LocalAppNavigator.current
    // The chip and the bot pill as the user left them, across restarts.
    val settings = koinInject<SettingsLocalDataSource>()
    var page by remember { mutableStateOf(settings.getEnum(ViewStateKeys.STATS_PAGE, StatsPage.SUMMARY)) }
    var botId by remember { mutableStateOf(settings.getString(ViewStateKeys.STATS_BOT, "").toLongOrNull()) }
    var period by remember { mutableStateOf(StatsPeriod.decode(settings.getString(ViewStateKeys.STATS_PERIOD, ""))) }
    var compare by remember { mutableStateOf(settings.getString(ViewStateKeys.STATS_COMPARE, "") == "true") }
    var periodSheet by rememberSaveable { mutableStateOf(false) }
    // A page is open over the grid, for this visit to the tab only: the grid is the way in.
    val visit = LocalTabVisit.current
    var enlargedOnVisit by rememberSaveable { mutableIntStateOf(NotEnlarged) }
    val enlarged = enlargedOnVisit == visit
    val bots = rememberEnabledBots()

    val canShortModel = rememberViewModel<CanShortViewModel>()
    LaunchedEffect(botId) { canShortModel.setScope(botId) }
    LifecycleResumeEffect(canShortModel) {
        canShortModel.startAutoSync()
        onPauseOrDispose { canShortModel.stopAutoSync() }
    }
    val canShort by canShortModel.state.collectAsState()
    val scalingModel = rememberViewModel<ScalingViewModel>()
    LaunchedEffect(botId) { scalingModel.setScope(botId) }
    LifecycleResumeEffect(scalingModel) {
        scalingModel.startAutoSync()
        onPauseOrDispose { scalingModel.stopAutoSync() }
    }
    val scales = scalingModel.state.collectAsState().value.scales
    val pages = statsPages(canShort, scales, page, balance = backtest == null)
    // What the pages and cards show; the chip and the sheet say it as it was picked.
    val shownPeriod = if (backtest == null) period else period.endingAt(backtest.toMs)
    // Long / Short or Adds / trims with a bot that hasn't them: Summary, until a bot that has is picked again.
    val shownPage = page.takeIf { it in pages } ?: StatsPage.SUMMARY

    LaunchedEffect(page) { settings.putEnum(ViewStateKeys.STATS_PAGE, page) }
    LaunchedEffect(botId) { settings.putString(ViewStateKeys.STATS_BOT, botId?.toString().orEmpty()) }
    LaunchedEffect(period) { settings.putString(ViewStateKeys.STATS_PERIOD, period.encode()) }
    LaunchedEffect(compare) { settings.putString(ViewStateKeys.STATS_COMPARE, compare.toString()) }
    if (periodSheet) {
        StatsPeriodSheet(
            period = period,
            compare = compare,
            botId = botId,
            onApply = { p, c ->
                period = p
                compare = c
            },
            onDismiss = { periodSheet = false }
        )
    }

    // Falls back to All when the chosen bot goes away (disabled or deleted).
    LaunchedEffect(bots, botId) {
        if (botId != null && bots.isNotEmpty() && bots.none { it.id == botId }) botId = null
    }

    // A backtest's candles and trades, on the pair that made the most: the chart has the others.
    val chartPair = remember(backtest) { backtest?.let { runPairs(it.trades).firstOrNull()?.pair } }
    val openChart = { navigator.push(AppRoute.Chart(BACKTEST_BOT_ID, chartPair.orEmpty())) }

    // No bar, as Pairs: the bot pills and the chips are the top (the tab bar names the tab).
    ProvideChrome(
        if (backtest == null) ScreenChrome(title = "Stats", barHidden = true)
        else ScreenChrome(
            title = backtest.strategy,
            subtitle = listOf(windowLabel(PeriodWindow(backtest.fromMs, backtest.toMs)), backtest.info.timeframe)
                .filter { it.isNotBlank() }.joinToString(" · "),
            items = listOfNotNull(
                ChromeAction(ChromeIcon.Chart, "Chart", onClick = openChart).takeIf { chartPair != null },
                ChromeAction(ChromeIcon.Compare, "Compare", onClick = { navigator.push(AppRoute.BacktestCompare(emptyList())) })
            )
        )
    )

    // Out here, so the grid is where it was when a card's page closes.
    val gridState = rememberLazyListState()

    val panesFit = LocalPanesFit.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = statsGridColumns(maxWidth)
        // Coming from Pairs with its chart beside it, Stats is first laid out in the pair list's pane:
        // not a narrow window, and gone in a frame (nothing opens beside Stats).
        // A backtest is the pane beside its list, and can be narrow there.
        if (columns == 1 && panesFit && backtest == null) return@BoxWithConstraints
        // A window that widens (a phone turned, a fold opened) stays on the page it was showing.
        val narrow = columns == 1 && maxWidth > 0.dp
        LaunchedEffect(narrow, visit) { if (narrow) enlargedOnVisit = visit }
        if (columns > 1 && !enlarged) {
            TrackPage(STATS_DASHBOARD_PAGE.of(backtest))
            Column(Modifier.fillMaxSize()) {
                // Always in view, unlike over a page: it filters every card.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (bots.size > 1) {
                        BotFilterRow(
                            bots = bots.map { it.id to it.name }, selectedBotId = botId, onSelect = { botId = it },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        // Said in words here, where a backtest opens: the bar only has its icon.
                        if (chartPair != null) {
                            TextButton(onClick = openChart, modifier = Modifier.padding(start = 8.dp)) {
                                Icon(Icons.Default.CandlestickChart, contentDescription = null)
                                Text("Trades on the chart", Modifier.padding(start = 8.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    StatsPeriodChip(period, onClick = { periodSheet = true }, modifier = Modifier.padding(end = 12.dp))
                }
                StatsDashboard(
                    botId = botId,
                    period = shownPeriod,
                    botCount = if (botId == null) bots.size else 1,
                    columns = columns,
                    longShort = canShort == true,
                    addsTrims = scales == true,
                    listState = gridState,
                    onOpen = {
                        page = it
                        enlargedOnVisit = visit
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        } else {
            TrackPage(shownPage.page.of(backtest))
            StatsPages(
                page = shownPage,
                pages = pages,
                onPageChange = { page = it },
                bots = bots,
                botId = botId,
                onBotChange = { botId = it },
                period = shownPeriod,
                pickedPeriod = period,
                compare = compare,
                onPeriodClick = { periodSheet = true },
                onClose = if (columns > 1) ({ enlargedOnVisit = NotEnlarged }) else null
            )
        }
    }
}

/** The usage-stats page: a backtest's pages are counted apart from the bots'. */
internal fun String.of(backtest: BacktestResult?): String = if (backtest == null) this else replaceFirst("stats/", "backtest/")

/** No visit: the grid shows. */
private const val NotEnlarged = -1

/** The widest a page of text or a table gets: wider, its columns are too far apart to read across. */
private val ReadablePageWidth = 840.dp

/** The pages that are charts filling the screen; the rest keep to [ReadablePageWidth]. */
private val StatsPage.fillsWidth: Boolean
    get() = when (this) {
        StatsPage.CUMULATIVE, StatsPage.EQUITY, StatsPage.DISTRIBUTION, StatsPage.TRADES_LOG,
        StatsPage.BEST_WORST, StatsPage.WHAT_IF -> true
        // A table or charts that can be wider; they keep the rest of the page to it themselves.
        StatsPage.PERFORMANCE, StatsPage.MARKET -> true
        StatsPage.SUMMARY, StatsPage.PROFIT, StatsPage.BALANCE, StatsPage.TIMING,
        StatsPage.CALENDAR, StatsPage.LONG_SHORT, StatsPage.ADDS_TRIMS -> false
    }

/**
 * A page per stat ([pages]), one at a time, with a chip each. The bot pills scroll away with the page, as on
 * Pairs, and the chips stay. [onClose] goes back to the grid the page was opened from (an arrow
 * before the chips, and Back); null where there is no grid.
 */
@Composable
private fun StatsPages(
    page: StatsPage,
    pages: List<StatsPage>,
    onPageChange: (StatsPage) -> Unit,
    bots: List<Bot>,
    botId: Long?,
    onBotChange: (Long?) -> Unit,
    period: StatsPeriod,
    /** [period] as the chip says it: a backtest's "3M" is a stretch of its own dates. */
    pickedPeriod: StatsPeriod,
    /** The period sheet's "Compare with the period before", for the Summary. */
    compare: Boolean,
    onPeriodClick: () -> Unit,
    onClose: (() -> Unit)?
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = onClose != null,
        onBackCompleted = { onClose?.invoke() }
    )

    val botRow = rememberCollapsingRow()
    // A pair's row on Market or Adds / trims: its screen, in this scope and period.
    val navigator = LocalAppNavigator.current
    val openPair: (String) -> Unit = { pair -> navigator.push(pairRowRoute(pair, botId, period)) }
    // A chip's page may not scroll (a chart that fills the height): bring the pills back.
    LaunchedEffect(page) { botRow.expand() }

    Column(modifier = Modifier.fillMaxSize().nestedScroll(botRow.connection)) {
        // The bot scope, as on Pairs: All, or one bot. Not with a single bot, which All already is.
        if (bots.size > 1) {
            BotFilterRow(
                bots = bots.map { it.id to it.name },
                selectedBotId = botId,
                onSelect = onBotChange,
                modifier = botRow.modifier,
                bottomPadding = 0.dp
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            onClose?.let { close ->
                IconButton(onClick = close, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "All stats")
                }
            }
            TabChipRow(
                labels = pages.map { it.label },
                selectedIndex = pages.indexOf(page),
                onSelect = { onPageChange(pages[it]) },
                // Under the pills, the chips' own touch margins are the gap (16dp, as between Profit's rows).
                topPadding = if (bots.size > 1) 0.dp else 8.dp,
                modifier = Modifier.weight(1f)
            )
            // Pinned after the chips, not one of them: it filters every page.
            StatsPeriodChip(
                pickedPeriod, onClick = onPeriodClick,
                modifier = Modifier.padding(end = 12.dp, top = if (bots.size > 1) 0.dp else 8.dp)
            )
        }
        // Full screen: each page's list scrolls behind the bottom bar, and a chart that
        // fills the height stops above it (both pad by LocalBottomBarPadding).
        // Swipe sideways between the chips' pages, as on the Bot screen. The range selectors
        // take their own drags.
        // No neighbours kept: most pages sync while they're composed.
        // Built anew when Long / Short or Adds / trims comes or goes: the pager would settle on a neighbour otherwise.
        key(pages) {
            TabPager(
                pageCount = pages.size,
                selectedIndex = pages.indexOf(page),
                onPageChange = { onPageChange(pages[it]) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                beyondViewportPageCount = 0,
                // Past the last page to the first, and back.
                wrap = true
            ) { index ->
                val shown = pages[index]
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Box(if (shown.fillsWidth) Modifier.fillMaxSize() else Modifier.widthIn(max = ReadablePageWidth).fillMaxSize()) {
                        when (shown) {
                            StatsPage.SUMMARY -> {
                                val model = rememberViewModel<GeneralViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                LaunchedEffect(compare) { model.setCompare(compare) }
                                SummaryPage(model)
                            }
                            StatsPage.BALANCE -> {
                                val model = rememberViewModel<BalanceViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                BalancePage(model)
                            }
                            StatsPage.PROFIT -> {
                                val model = rememberViewModel<ProfitOverTimeViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                ProfitOverTimePage(model)
                            }
                            StatsPage.CUMULATIVE -> {
                                val model = rememberViewModel<CumulativeProfitViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                CumulativeProfitPage(model)
                            }
                            StatsPage.EQUITY -> {
                                val model = rememberViewModel<WalletHistoryViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                WalletHistoryPage(model)
                            }
                            StatsPage.DISTRIBUTION -> {
                                val model = rememberViewModel<ProfitDistributionViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                ProfitDistributionPage(model)
                            }
                            StatsPage.TIMING -> {
                                val model = rememberViewModel<TimingViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                TimingPage(model)
                            }
                            StatsPage.CALENDAR -> {
                                val model = rememberViewModel<ClosedTradesViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                CalendarPage(model)
                            }
                            StatsPage.BEST_WORST -> {
                                val model = rememberViewModel<ClosedTradesViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                ExcursionsPage(model)
                            }
                            StatsPage.MARKET -> {
                                val model = rememberViewModel<MarketViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                val run = if (LocalBacktest.current == null) null else rememberViewModel<RunMarketViewModel>()
                                LaunchedEffect(period) { run?.setPeriod(period) }
                                MarketPage(model, run, ReadablePageWidth, onPairClick = openPair)
                            }
                            StatsPage.WHAT_IF -> {
                                val model = rememberViewModel<ClosedTradesViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                WhatIfPage(model)
                            }
                            StatsPage.LONG_SHORT -> {
                                val model = rememberViewModel<ClosedTradesViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                LongShortPage(model)
                            }
                            StatsPage.ADDS_TRIMS -> {
                                val model = rememberViewModel<ClosedTradesViewModel>()
                                val scaling = rememberViewModel<ScalingViewModel>()
                                LaunchedEffect(botId) {
                                    model.setScope(botId)
                                    scaling.setScope(botId)
                                }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                AddsTrimsPage(model, scaling, onPairClick = openPair)
                            }
                            StatsPage.TRADES_LOG -> {
                                val model = rememberViewModel<TradesLogViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                TradesLogPage(model)
                            }
                            StatsPage.PERFORMANCE -> {
                                val model = rememberViewModel<PerformanceViewModel>()
                                LaunchedEffect(botId) { model.setScope(botId) }
                                LaunchedEffect(period) { model.setPeriod(period) }
                                PerformancePage(model, ReadablePageWidth)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A row over a page that scrolls away as the page scrolls down and comes back once the page is
 * back at its top (as a list's first item would). Each Stats page has its own scroller, so this
 * listens to their nested scroll rather than being an item in one list.
 */
private class CollapsingRow {
    private var height by mutableIntStateOf(0)
    /** 0 shown, down to -[height] gone. Read only in layout, so scrolling doesn't recompose. */
    private var offset by mutableFloatStateOf(0f)

    fun expand() {
        offset = 0f
    }

    private fun take(dy: Float): Offset {
        val new = (offset + dy).coerceIn(-height.toFloat(), 0f)
        val used = new - offset
        offset = new
        return Offset(0f, used)
    }

    val connection = object : NestedScrollConnection {
        // Down the page: the row goes first.
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f) take(available.y) else Offset.Zero

        // Up: the page first, the row once the page is at its top.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f) take(available.y) else Offset.Zero
    }

    val modifier: Modifier = Modifier
        .clipToBounds()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val shown = (placeable.height + offset.roundToInt()).coerceAtLeast(0)
            layout(placeable.width, shown) { placeable.place(0, shown - placeable.height) }
        }
        .onSizeChanged { height = it.height }
}

@Composable
private fun rememberCollapsingRow() = remember { CollapsingRow() }
