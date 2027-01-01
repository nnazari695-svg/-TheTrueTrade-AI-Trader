package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.feature.common.navigation.SheetSize
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneBar
import com.codeskraps.freqdroid.feature.common.navigation.PaneBarHeight
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.ChartStyleSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.codeskraps.chartlib.ui.ChartViewState
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.formatAgo
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.domain.model.isEmpty
import com.codeskraps.freqdroid.feature.common.ui.CandlestickChart
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.domain.datasource.ChartStrategy
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import org.koin.compose.koinInject
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.columns
import com.codeskraps.freqdroid.feature.common.navigation.imageVector
import com.codeskraps.freqdroid.feature.common.ui.PairText

/**
 * The candle chart of [botId] on [initialPair] (the bot's first pair when blank), with the
 * indicators sheet (the bot's own set and templates) and the chart type sheet. It's always opened from a pair of a bot (Pairs, a
 * position, a trade), so the bar names both and there's nothing to pick.
 *
 * A backtest's too ([LocalBacktest]): on [tradeId], with a bar to go through the run ([RunBar]), the
 * pair's trades beside it or, without the room, in a sheet ([RunTradesList]), nothing to trade and
 * nothing newer to come.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartContent(initialPair: String, botId: Long, tradeId: Int? = null) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<ChartViewModel>()
    val state by viewModel.state.collectAsState()
    val sheets = rememberChartSheets()

    val backtest = LocalBacktest.current
    val isBacktest = backtest != null
    LaunchedEffect(Unit) {
        viewModel.load(initialPair, botId, tradeId)
    }
    val now by rememberChartClock(viewModel)

    ProvideChrome(
        ScreenChrome(
            title = state.pair.ifEmpty { "Chart" },
            titleIsPair = state.pair.isNotEmpty(),
            // Bot · timeframe · how fresh, short to fit the bar: "Binance · 5m · 12s ago".
            subtitle = listOfNotNull(
                state.bot?.name,
                state.candlesName.ifEmpty { null },
                state.lastUpdatedMs?.takeIf { !isBacktest }?.let { formatAgo(it, now) }
            ).joinToString(" · ").ifEmpty { null },
            items = chartActions(state, sheets) { navigator.push(it) }.drop(if (isBacktest) 1 else 0)
        )
    )

    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = LocalBottomBarPadding.current)) {
        val run = state.run
        if (backtest == null || run == null) {
            Charts(viewModel, state, sheets, Modifier.fillMaxSize())
            return@BoxWithConstraints
        }
        val settings = koinInject<SettingsLocalDataSource>()
        var beside by remember { mutableStateOf(settings.getString(ViewStateKeys.CHART_TRADES, "true") != "false") }
        val pairs = remember(backtest) { runPairs(backtest.trades) }
        // Here rather than in the list: a sheet's content is built again on iOS after App lock.
        var order by rememberSaveable { mutableStateOf(RunTradesOrder.NEWEST) }
        val hasRoom = maxWidth >= TradesBesideMinWidth
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                RunBar(run, state, viewModel, tradesShown = hasRoom && beside) {
                    if (hasRoom) {
                        beside = !beside
                        settings.putString(ViewStateKeys.CHART_TRADES, beside.toString())
                    } else {
                        sheets.trades = true
                    }
                }
                Charts(viewModel, state, sheets, Modifier.fillMaxWidth().weight(1f))
            }
            if (hasRoom && beside) {
                VerticalDivider()
                RunTradesList(
                    state.pair, pairs, run, order, { order = it }, viewModel::showPair, viewModel::showTrade, Modifier.width(TradesBesideWidth).fillMaxHeight()
                )
            }
        }
        if (sheets.trades && !hasRoom) {
            PlatformSheet("Trades", onDismiss = { sheets.trades = false }, size = SheetSize.Half) {
                RunTradesList(
                    state.pair, pairs, run, order, { order = it }, viewModel::showPair,
                    onTrade = {
                        sheets.trades = false
                        viewModel.showTrade(it)
                    },
                    bottomPadding = 16.dp + LocalBottomBarPadding.current
                )
            }
        }
    }
}

/** A backtest's trades beside its chart, and the least width that leaves the chart enough. */
private val TradesBesideWidth = 264.dp
private val TradesBesideMinWidth = 760.dp

/**
 * The bot workspace's chart of [botId] (`BotOverviewContent` on a wide screen): [pair] in place,
 * another pair swapping in ([ChartViewModel.showPair]), with its own bar of the chart's buttons
 * rather than the screen's, on a row with the bot's own bar where the workspace draws that
 * ([LocalPaneBar]). A blank [pair] is the bot's first whitelisted one.
 */
@Composable
fun ChartPanel(botId: Long, pair: String, modifier: Modifier = Modifier) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<ChartViewModel>(tag = "workspace-chart:$botId")
    val state by viewModel.state.collectAsState()
    val sheets = rememberChartSheets()

    LaunchedEffect(pair) {
        viewModel.load(pair, botId)
        viewModel.showPair(pair)
    }
    val now by rememberChartClock(viewModel)

    val barHeight = if (LocalPaneBar.current != null) PaneBarHeight else 48.dp
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().height(barHeight).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.pair.isNotEmpty()) {
                PairText(state.pair, style = MaterialTheme.typography.titleMedium)
            }
            val several = state.others.isNotEmpty()
            if (several) CandlesPicker(state, sheets, { viewModel.showInPlace(it, sheets) }, Modifier.padding(start = 4.dp))
            Text(
                text = listOfNotNull(
                    state.candlesName.takeIf { it.isNotEmpty() && !several },
                    state.lastUpdatedMs?.let { formatAgo(it, now) }
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = if (several) 4.dp else 12.dp).weight(1f)
            )
            chartActions(state, sheets, hasPicker = true) { navigator.push(it) }.forEach { action ->
                IconButton(onClick = action.onClick, enabled = action.enabled) {
                    Icon(action.icon.imageVector, contentDescription = action.label)
                }
            }
        }
        Charts(viewModel, state, sheets, Modifier.fillMaxWidth().weight(1f))
    }
}

/**
 * Through a backtest: a chart's width of candles back and on, and from trade to trade. The middle
 * shows or hides the list of them ([onTrades]).
 */
@Composable
private fun RunBar(run: RunPosition, state: ChartState, viewModel: ChartViewModel, tradesShown: Boolean, onTrades: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val visible = state.visibleCandles
        val view by viewModel.view.collectAsState()
        StepButton(Icons.Default.KeyboardDoubleArrowLeft, "Earlier candles", run.paged(later = false, visible, view) != null) {
            viewModel.page(later = false)
        }
        StepButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous trade", run.previousTrade(view) != null) {
            run.previousTrade(view)?.let(viewModel::showTrade)
        }
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // A phone has room for the figures, not for the words.
            val narrow = maxWidth < 200.dp
            Row(
                Modifier.clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = if (tradesShown) "Hide the trades" else "All trades", role = Role.Button, onClick = onTrades)
                    .heightIn(min = 48.dp).padding(horizontal = if (narrow) 4.dp else 12.dp),
                Arrangement.spacedBy(if (narrow) 6.dp else 8.dp), Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.List, contentDescription = null,
                    tint = if (tradesShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val trade = run.current?.let { run.trades.getOrNull(it) }
                Text(
                    when {
                        trade != null -> (if (narrow) "" else "Trade ") + "${run.current + 1} of ${run.trades.size}"
                        run.trades.isEmpty() -> "No trades"
                        run.trades.size == 1 -> "1 trade"
                        else -> "${run.trades.size} trades"
                    },
                    // The profit takes its room first.
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (trade != null) {
                    Text(
                        (if (trade.profitRatio > 0) "+" else "") + fmt2(trade.profitRatio * 100) + "%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (trade.profitRatio >= 0) ColorProfit else ColorLoss,
                        maxLines = 1
                    )
                }
            }
        }
        StepButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next trade", run.nextTrade(view) != null) {
            run.nextTrade(view)?.let(viewModel::showTrade)
        }
        StepButton(Icons.Default.KeyboardDoubleArrowRight, "Later candles", run.paged(later = true, visible, view) != null) {
            viewModel.page(later = true)
        }
    }
    val drawn = when (val strategy = run.strategy) {
        ChartStrategy.Saved -> null
        ChartStrategy.Current -> "Indicators and signals are from the strategy as it is on the server now, not as it ran."
        is ChartStrategy.None -> "No indicators or signals: the server couldn't load the strategy. ${strategy.why}"
    }
    val notes = if (state.candles.isEmpty()) emptyList() else listOfNotNull(
        "The server's candles don't match this backtest's prices: they were replaced since, or are another exchange's."
            .takeIf { state.pricesDiffer },
        drawn,
        "The server couldn't say what the strategy draws. Its indicators can be added under Indicators."
            .takeIf { state.plotUnknown && run.strategy !is ChartStrategy.None && state.plot.columns.isEmpty() }
    )
    notes.forEach { note ->
        Text(
            note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)
        )
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, contentDescription = label) }
}

/** Which of the chart's sheets is open. */
internal class ChartSheets(val second: SecondChartChoice) {
    /** The chart on screen, to move it by time. */
    val view = ChartViewState()
    /** Where a bot's next chart opens: at the dates the one before it was brought to, when not the newest. */
    var openAt: OpenAt? = null

    var style by mutableStateOf(false)
    var indicators by mutableStateOf(false)
    /** The other timeframes and pairs. */
    var candles by mutableStateOf(false)
    /** A backtest's trades, where they don't fit beside the chart. */
    var trades by mutableStateOf(false)
}

/** To open at [ms], if it's still [pair] on [other] by then. */
internal class OpenAt(val pair: String, val other: ChartCandles?, val ms: Long)

@Composable
internal fun rememberChartSheets(): ChartSheets {
    val settings = koinInject<SettingsLocalDataSource>()
    return remember { ChartSheets(SecondChartChoice(settings)) }
}

/** Other candles ([ChartViewModel.show]) at the dates in view. A backtest's place says that itself. */
private fun ChartViewModel.showInPlace(other: ChartCandles?, sheets: ChartSheets) {
    val shown = state.value
    if (shown.run == null && shown.other != other) {
        val last = shown.candles.lastOrNull()
        // Another pick before the last one's candles came: from where that one was to open.
        val at = if (last == null) sheets.openAt?.takeIf { it.pair == shown.pair }?.ms else sheets.view.edges?.last?.takeIf { it <= last.timestamp }
        sheets.openAt = at?.let { OpenAt(shown.pair, other, it) }
    }
    show(other)
}

/** The chart's buttons: trade the pair, other candles (unless the bar [hasPicker] for them), the chart type, the indicators. */
private fun chartActions(state: ChartState, sheets: ChartSheets, hasPicker: Boolean = false, push: (AppRoute) -> Unit): List<ChromeAction> = listOfNotNull(
    ChromeAction(
        icon = ChromeIcon.Trade,
        label = "Trade",
        enabled = state.bot != null && state.pair.isNotEmpty(),
        onClick = {
            push(
                AppRoute.Trade(
                    botId = state.bot?.id,
                    pair = state.pair.takeIf { it.isNotBlank() },
                    mode = TradeMode.AUTO
                )
            )
        }
    ),
    ChromeAction(ChromeIcon.Timeframe, "Timeframe", onClick = { sheets.candles = true })
        .takeIf { state.others.isNotEmpty() && !hasPicker },
    ChromeAction(ChromeIcon.Chart, "Chart type", onClick = { sheets.style = true }),
    ChromeAction(
        icon = ChromeIcon.PlotSettings,
        label = "Indicators",
        enabled = state.plotReady,
        onClick = { sheets.indicators = true }
    )
)

/**
 * Fresh while on screen, and again on coming back (from Trade); and a clock ticking between the
 * 30 s refreshes so "… ago" doesn't stand still.
 */
@Composable
internal fun rememberChartClock(viewModel: ChartViewModel): androidx.compose.runtime.State<Long> {
    LifecycleResumeEffect(viewModel) {
        viewModel.startAutoRefresh()
        onPauseOrDispose { viewModel.stopAutoRefresh() }
    }
    return produceState(currentTimeMillis()) {
        while (true) {
            delay(5_000)
            value = currentTimeMillis()
        }
    }
}

/** At the end of a backtest's candles that the user got to before the next ones did, or that has no next ones for an error. */
@Composable
private fun BoxScope.MoreCandlesNote(more: MoreCandles, state: ChartState, viewModel: ChartViewModel) {
    val view by viewModel.view.collectAsState()
    val shown = view ?: return
    val atEnd = if (more.later) shown.last >= state.candles.last().timestamp else shown.first <= state.candles.first().timestamp
    if (!atEnd && !more.failed) return
    Box(
        // The right edge is the price axis.
        Modifier.align(if (more.later) Alignment.CenterEnd else Alignment.CenterStart).padding(start = 16.dp, end = 80.dp)
    ) {
        if (more.failed) {
            FilledTonalButton(onClick = viewModel::retryMore) { Text(if (more.later) "Retry later candles" else "Retry earlier candles") }
        } else {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}

/** The chart itself (or why there's none), and its sheets; [tie] with another one beside it. */
@Composable
internal fun ChartBody(viewModel: ChartViewModel, state: ChartState, sheets: ChartSheets, modifier: Modifier, tie: ChartTie? = null) {
    val uiPrefs: UiPrefs = koinInject()
    val chartStyle by uiPrefs.chartStyle.collectAsState()
    val logScale by uiPrefs.chartLogScale.collectAsState()
    val timeZone by uiPrefs.timeZone.collectAsState()
    val markerPlacement by uiPrefs.chartMarkerPlacement.collectAsState()

    if (sheets.style) {
        ChartStyleSheet(
            current = chartStyle,
            onPick = uiPrefs::setChartStyle,
            logScale = logScale,
            onLogScaleChange = uiPrefs::setChartLogScale,
            onDismiss = { sheets.style = false }
        )
    }

    if (sheets.candles) {
        CandlesSheet(state, { viewModel.showInPlace(it, sheets) }, sheets.second, onDismiss = { sheets.candles = false })
    }

    if (sheets.indicators) {
        IndicatorsSheet(viewModel, state, onDismiss = { sheets.indicators = false })
    }

    Box(modifier) {
        when {
            state.error != null && state.candles.isEmpty() -> {
                Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    if (state.run != null) TextButton(onClick = viewModel::retry) { Text("Retry") }
                }
            }
            state.candles.isEmpty() && !state.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (state.pair.isEmpty()) "No pairs" else "No data",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // Another place in a backtest is another chart, as other candles are: the pan of the last one isn't its.
            state.candles.isNotEmpty() -> key(state.run?.place, state.other) {
                CandlestickChart(
                    candles = state.drawnCandles,
                    prevDayPx = state.candles.first().open,
                    trades = state.drawnTrades,
                    annotations = state.chartAnnotations,
                    plotConfig = state.drawnPlot.takeUnless { it.isEmpty },
                    indicatorData = state.drawnIndicators,
                    chartStyle = chartStyle,
                    logScale = logScale,
                    timeZone = timeZone,
                    openTradeStopLoss = state.openTradeStopLoss,
                    openTradeLiquidationPrice = state.openTradeLiquidationPrice,
                    pendingOrders = state.pendingOrders,
                    markerPlacement = markerPlacement,
                    subplotHeights = state.subplotHeights,
                    onSubplotHeightsChange = viewModel::setSubplotHeights,
                    visibleCandles = state.shownCandles,
                    onVisibleCandlesChange = viewModel::setVisibleCandles,
                    slidingWindow = state.run != null,
                    onVisibleRangeChange = { firstMs, lastMs ->
                        viewModel.setView(firstMs, lastMs)
                        // To the end of the last one.
                        tie?.onShows?.invoke(firstMs..lastMs + (liveCandleMs(state.timeframe) ?: 0L))
                    },
                    viewState = sheets.view,
                    onUserMove = tie?.onUserMove,
                    crosshairMs = tie?.crosshairMs,
                    onCrosshairChange = tie?.onCrosshair,
                    markedRange = tie?.marked,
                    maxVisibleCandles = MAX_WINDOW_CANDLES.toFloat().takeIf { state.run != null },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                )
                // After the chart, so it's there to be moved.
                DisposableEffect(Unit) {
                    sheets.openAt?.takeIf { it.pair == state.pair && it.other == state.other }?.let { sheets.view.endAt(it.ms) }
                    sheets.openAt = null
                    tie?.onOpened?.invoke(state.run?.place)
                    onDispose {}
                }
                state.more?.let { MoreCandlesNote(it, state, viewModel) }
            }
            state.isLoading -> {
                FreqDroidSpinner(Modifier.fillMaxSize())
            }
        }
    }
}
