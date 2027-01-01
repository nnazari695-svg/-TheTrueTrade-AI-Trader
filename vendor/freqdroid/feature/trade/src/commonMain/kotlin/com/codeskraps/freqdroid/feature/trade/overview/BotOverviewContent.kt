package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.sort.sortedOrders
import com.codeskraps.freqdroid.feature.common.sort.sortedPositions
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.feature.common.ui.botColor
import com.codeskraps.freqdroid.feature.common.ui.LockDuration
import com.codeskraps.freqdroid.feature.common.ui.LockSide
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.feature.common.navigation.LocalWorkspaceChart
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.ChromeMenu
import com.codeskraps.freqdroid.feature.common.navigation.ChromeMenuItem
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneBar
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.PaneBar
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberHideAmountsAction
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.botControlMenuItems
import com.codeskraps.freqdroid.feature.common.ui.rememberNotificationsAction
import com.codeskraps.freqdroid.feature.common.ui.rememberNotificationsEnabled
import com.codeskraps.freqdroid.feature.common.ui.BotControlSheets
import com.codeskraps.freqdroid.feature.common.ui.MessageSheet
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidth
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidthBesideDetail
import com.codeskraps.freqdroid.feature.common.ui.ResizablePanes
import com.codeskraps.freqdroid.feature.common.ui.workspaceChartSplit
import com.codeskraps.freqdroid.feature.common.ui.workspaceSummarySplit
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.codeskraps.freqdroid.domain.model.walletPoint
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.openOrders
import com.codeskraps.freqdroid.domain.model.positions
import com.codeskraps.freqdroid.domain.model.positionStake
import com.codeskraps.freqdroid.domain.model.openEntryOrderStake
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.BalancePieChart
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.feature.common.ui.CumulativeProfitChart
import com.codeskraps.freqdroid.feature.common.ui.TabChipRow
import com.codeskraps.freqdroid.feature.common.ui.TabPager
import com.codeskraps.freqdroid.feature.common.ui.rememberOuterFirstScroll
import com.codeskraps.freqdroid.feature.common.ui.PositionDistributionRow
import com.codeskraps.freqdroid.feature.common.ui.StakeUsedRow
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.formatAgo

internal const val CLOSED_TRADES_DISPLAY_CAP = 100
internal const val FILLS_DISPLAY_CAP = 100

/**
 * Everything about one bot: balance and period stats, then Positions, Orders, Fills, Closed and
 * Pairs tabs, with the bot's controls in the toolbar's ⋮ menu. Its stats are on the Stats tab.
 *
 * [isHome]: the Bots tab shows this itself when there's exactly one enabled bot (as Hyprr's
 * Portfolio with one wallet). Its bar is then the Bots list's, 🔔 and ⚙ Settings, plus the bot's
 * ⋮, whose Notifications entry it drops (the 🔔 is the same list with one bot). Pushed, one
 * level down, it has the ⋮ alone, with Notifications in it. With the rail
 * ([LocalWideShell]) ⚙ is there, and pushed it has no 👁 either. Its model is tagged by bot, so
 * switching to another single bot starts a fresh one.
 */
@Composable
fun BotOverviewContent(
    botId: Long,
    isHome: Boolean = false,
    /**
     * The bot's candle chart on a pair (`:feature:dashboard`'s `ChartPanel`): given, the screen
     * becomes the bot workspace when it's [BotWorkspaceMinWidth] wide, summary, chart and trades
     * at once.
     */
    chartPanel: (@Composable (pair: String, modifier: Modifier) -> Unit)? = null
) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<BotOverviewViewModel>(tag = "bot:$botId")
    remember(viewModel, botId) { viewModel.restoreChips(botId) }
    val state by viewModel.state.collectAsState()

    val botDataSource = koinInject<BotLocalDataSource>()
    // Starts from the bot the ViewModel already shows, so coming back from a pushed
    // screen doesn't flash "No bot selected" and lose the scroll position.
    val bot by remember(botId) {
        botDataSource.observeBots().map { bots -> bots.firstOrNull { it.id == botId } }
    }.collectAsState(initial = viewModel.shownBot?.takeIf { it.id == botId })

    // What a backtest of it can run on.
    val backtestServers by remember {
        botDataSource.observeAllBots().map { bots -> bots.filter { it.kind == BotKind.BACKTEST } }
    }.collectAsState(initial = emptyList())

    LaunchedEffect(bot) {
        bot?.let { viewModel.setBot(it) }
    }

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    val notifications = if (isHome) rememberNotificationsAction() else null
    // With the rail, Settings is there, and the eye only on the Bots tab's own screen.
    val rail = LocalWideShell.current
    val hideAmounts = rememberHideAmountsAction().takeIf { isHome || !rail }
    val notificationsEnabled = rememberNotificationsEnabled()
    val shownBot = bot
    // Its websocket is open: changes show as they happen (docs/design-websocket.md).
    val liveBots by koinInject<BotEventSource>().connected.collectAsState()
    val isLive = shownBot != null && shownBot.id in liveBots
    // Green while the bot answers (or its websocket is open), red when it doesn't.
    val connectionDot = when {
        shownBot == null -> null
        isLive || state.connection == BotStatus.ONLINE -> ColorProfit
        state.connection != null -> ColorLoss
        else -> null
    }
    val chrome = ScreenChrome(
        title = shownBot?.name ?: "Bot",
        // "Running ● 8s ago": the bot's state, whether it answers, when the app last heard.
        subtitle = listOfNotNull(
            if (state.isResyncing) "Re-syncing…" else null,
            state.generalInfo?.botState?.takeIf { it.isNotBlank() }?.let(::botStateLabel)
        ).joinToString(" · ").ifEmpty { null },
        subtitleDot = connectionDot,
        subtitleAfterDot = state.lastUpdatedMs?.let { formatAgo(it) },
        // A chart or a trade starts from a pair: the Positions and Pairs rows.
        items = if (shownBot == null) emptyList() else listOfNotNull(
            hideAmounts,
            notifications,
            if (isHome && !rail) ChromeAction(
                icon = ChromeIcon.Settings,
                label = "Settings",
                onClick = { navigator.push(AppRoute.Settings) }
            ) else null,
            ChromeMenu(
                label = "Bot actions",
                items = botControlMenuItems(
                    botId = shownBot.id,
                    botName = shownBot.name,
                    botState = state.generalInfo?.botState.orEmpty(),
                    onAction = viewModel.botControl::requestAction,
                    onShowConfig = { navigator.push(AppRoute.BotConfig(shownBot.id)) }
                ) + listOfNotNull(
                    ChromeMenuItem("Logs", { navigator.push(AppRoute.Logs(shownBot.id)) }, dividerBefore = true)
                ) + backtestServers.map { server ->
                    ChromeMenuItem(
                        if (backtestServers.size == 1) "Backtest this bot" else "Backtest on ${server.name}",
                        { navigator.push(AppRoute.BacktestNew(server.id, shownBot.id)) }
                    )
                } + listOfNotNull(
                    // Fetches all of the bot's trades and stats again, for a bot started on a new DB.
                    ChromeMenuItem("Full re-sync", viewModel::resync, enabled = !state.isResyncing),
                    if (isHome) null else ChromeMenuItem(
                        "Notifications",
                        { navigator.push(AppRoute.Notifications(shownBot.name)) },
                        // Greyed out with notifications off, as the Bots tab then has no 🔔.
                        enabled = notificationsEnabled
                    ),
                    ChromeMenuItem("Edit bot", { navigator.push(AppRoute.BotSetup(shownBot.id)) })
                )
            )
        )
    )

    // With a detail beside (TwoPane.kt's WorkspaceWithDetailMinWidth), the chart may be narrower.
    val workspaceMinWidth = if (LocalPaneDetail.current != null) BotWorkspaceMinWidthBesideDetail else BotWorkspaceMinWidth
    val paneBar = LocalPaneBar.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val workspaceChart = chartPanel?.takeIf { shownBot != null && maxWidth >= workspaceMinWidth }
        // The workspace has the bot's bar over the summary, on one row with the chart's own, except
        // on the iPad, where SwiftUI has it over both.
        val barOverSummary = workspaceChart != null && paneBar != null
        ProvideChrome(if (barOverSummary) chrome.hidden() else chrome)

        if (shownBot == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Bot not found", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // Each section handles its own empty/loading state — the ViewModel fills them in
            // progressively as the local DB and remote fetches resolve.
            OverviewContent(
                botId = shownBot.id,
                state = state,
                controls = rememberListControls(viewModel),
                botColor = botColor(shownBot.color),
                onPeriodSelected = viewModel::selectPeriod,
                onTabSelected = viewModel::selectTab,
                onChartSelected = viewModel::selectChart,
                onOpenTrade = { tradeBotId, tradeId -> navigator.push(AppRoute.TradeDetail(tradeBotId, tradeId)) },
                onOpenChart = { pair -> navigator.push(AppRoute.Chart(shownBot.id, pair)) },
                chartPanel = workspaceChart,
                summaryBar = if (barOverSummary) {
                    { PaneBar(chrome, paneBar.onBack) }
                } else null,
                pairActions = PairActions(
                    addToBlacklist = viewModel::addBlacklistPair,
                    removeFromBlacklist = viewModel::removeBlacklistPair,
                    deleteLock = viewModel::deleteLock,
                    addLock = { pair, side, duration, reason -> viewModel.addLock(pair, side.apiValue, duration.ms, reason) }
                ),
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    BotControlSheets(viewModel.botControl)
    state.pairError?.let { error ->
        MessageSheet(title = "Couldn't update", message = error, onDismiss = viewModel::dismissPairError)
    }
}

/** "running" → "Running", "reload_config" → "Reload config". */
private fun botStateLabel(state: String): String =
    state.replace('_', ' ').replaceFirstChar { it.uppercase() }

/** What the Pairs tab can change on the bot. */
internal class PairActions(
    val addToBlacklist: (String) -> Unit,
    val removeFromBlacklist: (String) -> Unit,
    val deleteLock: (Int) -> Unit,
    val addLock: (pair: String, side: LockSide, duration: LockDuration, reason: String) -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OverviewContent(
    botId: Long,
    state: BotOverviewState,
    controls: ListControls,
    /** The bot's colour (the theme's primary on Default), for the Equity line, as on Stats. */
    botColor: Color,
    onPeriodSelected: (OverviewPeriod) -> Unit,
    onTabSelected: (OverviewTab) -> Unit,
    onChartSelected: (OverviewChart) -> Unit,
    onOpenTrade: (botId: Long, tradeId: Int) -> Unit,
    onOpenChart: (pair: String) -> Unit,
    /** The workspace's chart; null when the screen isn't wide enough to be one. */
    chartPanel: (@Composable (pair: String, modifier: Modifier) -> Unit)?,
    /** The bot's bar, over the workspace's summary; null when the shell draws it over the screen. */
    summaryBar: (@Composable () -> Unit)?,
    pairActions: PairActions,
    modifier: Modifier = Modifier
) {
    val stakeCurrency = state.balance.stakeCurrency.ifBlank { state.generalInfo?.stakeCurrency.orEmpty() }

    val cutoffMs = remember(state.selectedPeriod) {
        if (state.selectedPeriod == OverviewPeriod.ALL) 0L
        else currentTimeMillis() - state.selectedPeriod.approxMs
    }
    val livePoint = state.balanceFetchedAtMs?.let { state.balance.walletPoint(it) }
    val periodPoints = remember(state.walletHistory, cutoffMs, livePoint) {
        equityPoints(state.walletHistory?.points.orEmpty(), cutoffMs, livePoint)
    }
    // Closed trades sorted ascending by closeDate, filtered by the active period. Used for both
    // the period stats and the cumulative chart.
    val periodClosedTrades = remember(state.closedTrades, cutoffMs) {
        closedTradesInPeriod(state.closedTrades, cutoffMs)
    }
    val cumulative = remember(periodClosedTrades) { cumulativePoints(periodClosedTrades) }
    val positions = remember(state.openTrades, controls.positionSort) {
        state.openTrades.positions().sortedPositions(controls.positionSort)
    }
    val orders = remember(state.openTrades, controls.orderSort) {
        state.openTrades.openOrders().sortedOrders(controls.orderSort)
    }

    val tabs = OverviewTab.entries
    val selectedIndex = tabs.indexOf(state.selectedTab).coerceAtLeast(0)
    val labels = tabs.map { tab ->
        val count = when (tab) {
            OverviewTab.POSITIONS -> positions.size
            OverviewTab.ORDERS -> orders.size
            else -> 0
        }
        if (count > 0) "${tab.label} ($count)" else tab.label
    }

    val summary = SummaryInputs(
        state = state,
        botColor = botColor,
        periodPoints = periodPoints,
        cutoffMs = cutoffMs,
        periodClosedTrades = periodClosedTrades,
        cumulative = cumulative,
        onPeriodSelected = onPeriodSelected,
        onChartSelected = onChartSelected
    )
    val page: @Composable (Int, (botId: Long, tradeId: Int) -> Unit, (String) -> Unit) -> Unit = { index, openTrade, openChart ->
        TabPage(
            tab = tabs[index],
            state = state,
            controls = controls,
            positions = positions,
            orders = orders,
            stakeCurrency = stakeCurrency,
            onOpenTrade = openTrade,
            onOpenChart = openChart,
            pairActions = pairActions
        )
    }

    Box(modifier) {
        if (chartPanel != null) {
            BotWorkspace(
                botId = botId,
                state = state,
                summary = summary,
                summaryBar = summaryBar,
                labels = labels,
                selectedIndex = selectedIndex,
                onTabSelected = { onTabSelected(tabs[it]) },
                defaultPair = positions.firstOrNull()?.pair,
                chartPanel = chartPanel,
                onOpenTrade = onOpenTrade,
                page = page
            )
        } else {
            PhoneOverview(
                state = state,
                summary = summary,
                labels = labels,
                selectedIndex = selectedIndex,
                onTabSelected = { onTabSelected(tabs[it]) },
                pageCount = tabs.size,
                page = { page(it, onOpenTrade, onOpenChart) }
            )
        }
    }
}

/**
 * The phone's (and a narrow window's) bot screen. Like Hyprr's wallet: the summary scrolls away,
 * the tab chips stick to the top, and the pages below swipe sideways. Each page has its own list;
 * the outer list scrolls first.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhoneOverview(
    state: BotOverviewState,
    summary: SummaryInputs,
    labels: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    pageCount: Int,
    page: @Composable (Int) -> Unit
) {
    val listState = rememberLazyListState()
    val outerFirst = rememberOuterFirstScroll(listState)

    // After a tab change (tap or swipe) bring the sticky chips to the top, so the new tab's
    // first rows aren't left under the header. Not on the first composition: the screen opens
    // at the top.
    var skipFirstTabEffect by remember { mutableStateOf(true) }
    LaunchedEffect(state.selectedTab) {
        if (skipFirstTabEffect) {
            skipFirstTabEffect = false
            return@LaunchedEffect
        }
        if (listState.firstVisibleItemIndex < TABS_ITEM_INDEX) listState.animateScrollToItem(TABS_ITEM_INDEX)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        var tabBarHeight by remember { mutableStateOf(0.dp) }
        // The pages are exactly as tall as the space below the sticky chips, so the outer list
        // stops scrolling when a page's top meets them and every tab has the same height.
        val pageHeight = (maxHeight - tabBarHeight).coerceAtLeast(0.dp)

        LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
            item("header") {
                OverviewSummary(summary, Modifier.fillMaxWidth())
            }
            stickyHeader("tabs") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .onSizeChanged { tabBarHeight = with(density) { it.height.toDp() } }
                ) {
                    TabChipRow(
                        labels = labels,
                        selectedIndex = selectedIndex,
                        onSelect = onTabSelected
                    )
                }
            }
            item("pages") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pageHeight)
                        .nestedScroll(outerFirst)
                ) {
                    TabPager(
                        pageCount = pageCount,
                        selectedIndex = selectedIndex,
                        onPageChange = onTabSelected
                    ) { index ->
                        page(index)
                    }
                }
            }
        }
    }
}

/** What the summary ([OverviewSummary]) draws, worked out once for the period. */
private class SummaryInputs(
    val state: BotOverviewState,
    val botColor: Color,
    val periodPoints: List<com.codeskraps.freqdroid.domain.model.WalletPoint>,
    val cutoffMs: Long,
    val periodClosedTrades: List<com.codeskraps.freqdroid.domain.model.Trade>,
    val cumulative: List<com.codeskraps.freqdroid.feature.common.ui.CumulativePoint>,
    val onPeriodSelected: (OverviewPeriod) -> Unit,
    val onChartSelected: (OverviewChart) -> Unit,
)

/**
 * The bot's balance, stake, period stats, performance and its equity, profit or balance chart:
 * above the tabs on a phone, the workspace's left column.
 */
@Composable
private fun OverviewSummary(inputs: SummaryInputs, modifier: Modifier) {
    val state = inputs.state
    val periodClosedTrades = inputs.periodClosedTrades
    val cumulative = inputs.cumulative
    val periodPoints = inputs.periodPoints
    val cutoffMs = inputs.cutoffMs
    val botColor = inputs.botColor
    val onPeriodSelected = inputs.onPeriodSelected
    val onChartSelected = inputs.onChartSelected
    Column(modifier = modifier) {
        if (state.isStalled) {
            StalledBanner(lastProcessTs = state.health?.lastProcessTs)
        }
        BalanceHeader(state = state)

        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            // Fall back to wallet total when bot doesn't expose `available_capital`
            val availableForStake =
                state.generalInfo?.availableCapital?.takeIf { it > 0.0 }
                    ?: state.balance.total.takeIf { it > 0.0 }
            StakeUsedRow(
                used = state.openTrades.positionStake(),
                available = availableForStake,
                inOrders = state.openTrades.openEntryOrderStake()
            )

            // Long / short only for a bot whose config allows shorts; at stoploss only on futures.
            val info = state.generalInfo
            if (info?.shortAllowed == true) {
                PositionDistributionRow(openTrades = state.openTrades)
            }
            if (info?.tradingMode == "futures") {
                StoplossOutcomeRow(openTrades = state.openTrades, balance = state.balance.total)
            }

            Spacer(Modifier.height(8.dp))
            PeriodSelector(state.selectedPeriod, onPeriodSelected)
            Spacer(Modifier.height(8.dp))

            PeriodStats(state = state, periodClosedTrades = periodClosedTrades)
        }

        Spacer(Modifier.height(12.dp))

        PerformanceSection(
            periodClosedTrades = periodClosedTrades,
            openTrades = state.openTrades,
            startingBalance = state.balance.startingCapital
        )

        Spacer(Modifier.height(12.dp))

        ChartSelector(selected = state.chart, onSelect = onChartSelected)
        // As much space above the chart as below it, to the tabs' chips: the chips'
        // touch area and rows add 12dp above and 16dp below.
        Spacer(Modifier.height(12.dp))
        val chartModifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .padding(horizontal = 16.dp)
        when (state.chart) {
            OverviewChart.EQUITY -> EquitySection(
                state = state,
                color = botColor,
                periodPoints = periodPoints,
                cutoffMs = cutoffMs,
                modifier = chartModifier
            )
            OverviewChart.CUMULATIVE -> ChartOrMessage(
                message = if (cumulative.isEmpty()) "No closed trades in this period" else null,
                modifier = chartModifier
            ) {
                CumulativeProfitChart(
                    points = cumulative,
                    openProjection = openProjection(cumulative, state.openTrades),
                    modifier = Modifier.fillMaxSize()
                )
            }
            OverviewChart.BALANCE -> {
                val currencies = state.balance.currencies.filter { it.estStake > 0.0 }
                ChartOrMessage(
                    message = if (currencies.isEmpty()) "No balance yet" else null,
                    modifier = chartModifier
                ) {
                    BalancePieChart(
                        currencies = currencies,
                        stakeCurrency = state.balance.stakeCurrency,
                        inOpenOrders = state.openTrades.openEntryOrderStake(),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

/** Index of the sticky tab chips in [OverviewContent]'s list: after the one header item. */
private const val TABS_ITEM_INDEX = 1

/**
 * The bot workspace, on a wide screen (FreqUI's Trade page): the summary in a column on the left,
 * the candle chart on the right with the trade tabs under it, each column with its bar on top
 * (the bot's is [summaryBar]), with dividers to drag where there's
 * room for it ([workspaceSummarySplit], [workspaceChartSplit]). A pair (Pairs
 * tab) shows on the chart in place; a trade shows its pair there and opens beside the workspace
 * (`:feature:bot`'s `TwoPane.kt`). The chart starts on the first position's pair.
 */
@Composable
private fun BotWorkspace(
    botId: Long,
    state: BotOverviewState,
    summary: SummaryInputs,
    summaryBar: (@Composable () -> Unit)?,
    labels: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    defaultPair: String?,
    chartPanel: @Composable (pair: String, modifier: Modifier) -> Unit,
    onOpenTrade: (botId: Long, tradeId: Int) -> Unit,
    page: @Composable (Int, (botId: Long, tradeId: Int) -> Unit, (String) -> Unit) -> Unit
) {
    var chosenPair by rememberSaveable { mutableStateOf<String?>(null) }
    // A trade's Chart in the pane beside shows its pair here (WorkspaceChart).
    val workspaceChart = LocalWorkspaceChart.current
    DisposableEffect(workspaceChart, botId) {
        val detach = workspaceChart?.attach(botId) { chosenPair = it }
        onDispose { detach?.invoke() }
    }
    // The trade open beside (a click, back or forward to it, a link) shows its pair: the click's
    // own pair is lost when this screen moves from the right pane to the left one with it.
    val besideTrade = (LocalPaneDetail.current as? AppRoute.TradeDetail)?.takeIf { it.botId == botId }
    val besidePair = besideTrade?.let { open ->
        (state.openTrades.firstOrNull { it.tradeId == open.tradeId } ?: state.closedTrades.firstOrNull { it.tradeId == open.tradeId })?.pair
    }
    LaunchedEffect(besidePair) { if (besidePair != null) chosenPair = besidePair }
    val openTrade: (Long, Int) -> Unit = { botId, tradeId ->
        (state.openTrades.firstOrNull { it.tradeId == tradeId } ?: state.closedTrades.firstOrNull { it.tradeId == tradeId })
            ?.let { chosenPair = it.pair }
        onOpenTrade(botId, tradeId)
    }
    val uiPrefs: UiPrefs = koinInject()
    val summaryWidth by uiPrefs.workspaceSummaryWidth.collectAsState()
    val chartShare by uiPrefs.workspaceChartShare.collectAsState()
    val besideDetail = LocalPaneDetail.current != null
    ResizablePanes(
        orientation = Orientation.Horizontal,
        split = { width -> workspaceSummarySplit(width, besideDetail, summaryWidth?.dp) },
        onResize = { size, _ -> uiPrefs.setWorkspaceSummaryWidth(size?.value) },
        label = "Resize summary and chart",
        modifier = Modifier.fillMaxSize(),
        first = {
            Column(Modifier.fillMaxSize()) {
                summaryBar?.invoke()
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    OverviewSummary(summary, Modifier.fillMaxWidth())
                }
            }
        },
        second = {
            ResizablePanes(
                orientation = Orientation.Vertical,
                split = { height -> workspaceChartSplit(height, chartShare) },
                onResize = { size, height -> uiPrefs.setWorkspaceChartShare(size?.let { it / height }) },
                label = "Resize chart and trades",
                modifier = Modifier.fillMaxSize(),
                first = { chartPanel(chosenPair ?: defaultPair.orEmpty(), Modifier.fillMaxSize()) },
                second = {
                    Column(Modifier.fillMaxSize()) {
                        TabChipRow(labels = labels, selectedIndex = selectedIndex, onSelect = onTabSelected)
                        TabPager(
                            pageCount = labels.size,
                            selectedIndex = selectedIndex,
                            onPageChange = onTabSelected,
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        ) { index ->
                            page(index, openTrade) { chosenPair = it }
                        }
                    }
                }
            )
        }
    )
}
