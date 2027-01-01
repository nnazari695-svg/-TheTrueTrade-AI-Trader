package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.PaneSplit
import com.codeskraps.freqdroid.feature.common.ui.ResizablePanes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Where a second chart is, for other candles next to the strategy's own. */
internal enum class SecondChart(val label: String) { NONE("One chart"), BELOW("Second chart below"), BESIDE("Second chart beside") }

/** The least of a window that isn't a phone's, also one on its side. */
private val LeastWindow = 600.dp

private val LeastWidth = 320.dp
private val LeastHeight = 200.dp

/** The places a chart area of [width] by [height] has for a second one; none on a phone. */
internal fun secondCharts(width: Dp, height: Dp, window: Dp): List<SecondChart> = buildList {
    if (window < LeastWindow) return@buildList
    if (height >= LeastHeight * 2) add(SecondChart.BELOW)
    if (width >= LeastWidth * 2) add(SecondChart.BESIDE)
}

/** The layout picked, kept on this device, and what there's [room] for: the other place when it doesn't fit. */
internal class SecondChartChoice(private val settings: SettingsLocalDataSource) {
    var picked by mutableStateOf(settings.getEnum(ViewStateKeys.CHART_SECOND, SecondChart.NONE))
        private set
    var room by mutableStateOf(emptyList<SecondChart>())
    val shown: SecondChart
        get() = if (picked == SecondChart.NONE || picked in room) picked else room.firstOrNull() ?: SecondChart.NONE

    fun pick(second: SecondChart) {
        picked = second
        settings.putEnum(ViewStateKeys.CHART_SECOND, second)
    }

    /** The first one's part of the room, where the divider was left. */
    fun share(of: SecondChart): Float = settings.getString(ViewStateKeys.chartSecondShare(of.name), "").toFloatOrNull() ?: 0.5f
    fun setShare(of: SecondChart, share: Float?) = settings.putString(ViewStateKeys.chartSecondShare(of.name), share?.toString().orEmpty())
}

/**
 * The chart of [viewModel], and with the room and [ChartSheets.second] picked, a second one of the same
 * pair on other candles, linked to it ([ChartLink]).
 */
@Composable
internal fun Charts(viewModel: ChartViewModel, state: ChartState, sheets: ChartSheets, modifier: Modifier = Modifier) {
    val choice = sheets.second
    val window = LocalWindowInfo.current.containerSize
    val leastSide = with(LocalDensity.current) { minOf(window.width, window.height).toDp() }
    // The same chart in either layout: another would lose the user's pan.
    val first = remember(viewModel) {
        movableContentOf<ChartState, ChartTie?, Modifier> { shown, tie, place -> ChartBody(viewModel, shown, sheets, place, tie) }
    }
    BoxWithConstraints(modifier) {
        val room = secondCharts(maxWidth, maxHeight, leastSide)
        SideEffect { choice.room = room }
        // A pair the strategy uses nothing else for has nothing to put there.
        val layout = if (state.others.isEmpty() && state.othersKnown) SecondChart.NONE else choice.shown
        if (layout == SecondChart.NONE) return@BoxWithConstraints first(state, null, Modifier.fillMaxSize())

        val second = rememberViewModel<ChartViewModel>(tag = "second-chart:${state.bot?.id}")
        val secondState by second.state.collectAsState()
        rememberChartClock(second)
        LaunchedEffect(state.bot, state.pair, state.others, state.plotReady, state.ownTimeframe, state.plot, state.showSignals, state.showAnnotations) {
            second.follow(viewModel.state.value)
        }
        val secondSheets = rememberChartSheets()
        val link = remember(second) {
            ChartLink(
                { sheets.view.edges?.last }, sheets.view::endAt, { secondSheets.view.showInView(it.first, it.last) },
                trade = {
                    val room = AROUND_TRADE * (second.state.value.run?.run?.candleMs ?: 0L)
                    viewModel.state.value.run?.let { run -> run.current?.let(run.trades::getOrNull) }
                        ?.let { it.openedMs - room..it.closedMs + room }
                }
            )
        }
        LaunchedEffect(link) {
            // The first said what it shows before there was a second.
            viewModel.view.value?.let { link.firstShows(it.first..it.last + (liveCandleMs(viewModel.state.value.timeframe) ?: 0L)) }
        }
        if (state.run != null) {
            // Dragged past the candles held: those next to them are on their way, but far off is another place.
            LaunchedEffect(link) {
                snapshotFlow { link.pulledTo }.collectLatest {
                    delay(JUMP_AFTER_MS)
                    link.jumpFirst(viewModel::lookAt)
                }
            }
            LaunchedEffect(link) {
                // Also when it's the second that went elsewhere, to finer candles say; not while the user drags it.
                snapshotFlow { link.wanted.takeIf { link.pulledTo == null } to secondState.run?.place }.collectLatest { (wanted, _) ->
                    delay(JUMP_AFTER_MS)
                    wanted?.let { second.lookAt(it.last) }
                }
            }
            LaunchedEffect(secondState.candles.firstOrNull()?.timestamp, secondState.candles.lastOrNull()?.timestamp) { link.secondSlid() }
            LaunchedEffect(state.candles.firstOrNull()?.timestamp, state.candles.lastOrNull()?.timestamp) { link.firstSlid() }
        }
        val firstTie = ChartTie(
            crosshairMs = link.secondCrosshair, onCrosshair = { link.firstCrosshair = it },
            onShows = link::firstShows, onUserMove = { _, _ -> link.firstMoved() }, onOpened = link::firstOpened
        )
        val secondTie = ChartTie(
            crosshairMs = link.firstCrosshair, onCrosshair = { link.secondCrosshair = it },
            marked = link.marked, onUserMove = link::secondMoved, onOpened = { link.secondOpened() }
        )
        val sideBySide = layout == SecondChart.BESIDE
        var share by remember(layout) { mutableStateOf(choice.share(layout)) }
        val least = if (sideBySide) LeastWidth else LeastHeight
        ResizablePanes(
            orientation = if (sideBySide) Orientation.Horizontal else Orientation.Vertical,
            split = { all -> PaneSplit.of(least, all - least, all / 2, all * share) },
            onResize = { size, all ->
                share = size?.let { it / all } ?: 0.5f
                choice.setShare(layout, size?.let { it / all })
            },
            label = "Resize the two charts",
            modifier = Modifier.fillMaxSize(),
            first = { first(state, firstTie, Modifier.fillMaxSize()) },
            second = {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (secondState.others.isNotEmpty()) CandlesPicker(secondState, secondSheets, second::show)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { choice.pick(SecondChart.NONE) }) {
                            Icon(Icons.Default.Close, contentDescription = "Close the second chart")
                        }
                    }
                    ChartBody(second, secondState, secondSheets, Modifier.fillMaxWidth().weight(1f), secondTie)
                }
            }
        )
    }
}

/** How long a drag rests before a place that isn't held is fetched. */
private const val JUMP_AFTER_MS = 250L

/** What a chart has to do with the other one of two. */
internal class ChartTie(
    val crosshairMs: Long?,
    val onCrosshair: (Long?) -> Unit,
    val marked: LongRange? = null,
    val onShows: (LongRange) -> Unit = {},
    val onUserMove: (from: LongRange, to: LongRange) -> Unit,
    /** Another chart is on screen: other candles, or another place of a backtest. */
    val onOpened: (place: Int?) -> Unit
)
