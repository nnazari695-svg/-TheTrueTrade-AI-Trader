package com.codeskraps.freqdroid.feature.dashboard.logs

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LogColors
import com.codeskraps.freqdroid.feature.common.ui.logLine
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** The logs screen: the logs of bot [botId] (opened from the bot's screen). */
@Composable
fun LogsContent(botId: Long) {
    val viewModel = rememberViewModel<LogsViewModel>()
    val state by viewModel.state.collectAsState()
    val botDataSource = koinInject<BotLocalDataSource>()
    val bots by botDataSource.observeBots().collectAsState(initial = null)
    val bot = bots?.firstOrNull { it.id == botId }

    // Follows edits to the bot; the ViewModel reloads only when its connection changes.
    LaunchedEffect(bot) {
        bot?.let { viewModel.setBot(it) }
    }

    // Auto-load runs only while the screen is on, not behind another or in the background.
    LifecycleResumeEffect(Unit) {
        viewModel.setResumed(true)
        onPauseOrDispose { viewModel.setResumed(false) }
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val entries = state.entries

    ProvideChrome(
        ScreenChrome(
            title = "Logs",
            subtitle = listOfNotNull(bot?.name, "auto-load".takeIf { state.autoLoad })
                .joinToString(" · ").ifEmpty { null },
            items = listOf(
                ChromeAction(
                    icon = ChromeIcon.ScrollToBottom,
                    label = "Scroll to bottom",
                    onClick = { scope.launch { listState.animateScrollToItem(entries.lastIndex.coerceAtLeast(0)) } },
                    enabled = entries.isNotEmpty() && listState.canScrollForward
                ),
                // Auto-load: play to start following the bot's new lines, pause to stop.
                ChromeAction(
                    icon = if (state.autoLoad) ChromeIcon.Pause else ChromeIcon.Play,
                    label = if (state.autoLoad) "Stop auto-load" else "Auto-load",
                    onClick = { viewModel.setAutoLoad(!state.autoLoad) },
                    enabled = bot != null
                ),
                ChromeAction(
                    icon = ChromeIcon.Refresh,
                    label = "Refresh logs",
                    onClick = { viewModel.refresh() },
                    enabled = bot != null && !state.isRefreshing
                )
            )
        )
    )

    if (bots != null && bot == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Bot not found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
        state.error != null && entries.isEmpty() -> {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
            }
        }
        entries.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No logs", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> LogList(entries, state.firstKey, listState, Modifier.fillMaxSize())
    }
}

private val LogTextStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)

/**
 * The lines, oldest first, on the dark log background; long lines scroll sideways together.
 * It pans freely, both ways at once, as the WebView it replaced did (see [panBoth]). With a
 * mouse: the wheel or trackpad ([wheelScroll]), the scrollbars ([LogScrollbars]) and the keys
 * ([logKeys]).
 * It opens at the newest line and follows new ones while it's at the bottom; scrolled up, it
 * stays on what's shown (lines keep their keys, [LogsState.firstKey]) and the toolbar's ↓ goes
 * back down.
 */
@Composable
private fun LogList(entries: List<LogEntry>, firstKey: Long, listState: LazyListState, modifier: Modifier) {

    // Following the newest line: until the user scrolls up, again once they're back at the bottom.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollDown) -> if (scrolling) follow = !canScrollDown }
    }
    val lastKey = firstKey + entries.lastIndex
    LaunchedEffect(lastKey) {
        if (follow) listState.scrollToItem(entries.lastIndex)
    }

    // Wide enough for the longest line: monospace, so its length times a character's width.
    val measurer = rememberTextMeasurer()
    val charWidthPx = remember(measurer) { measurer.measure("0".repeat(100), LogTextStyle).size.width / 100f }
    val longest = remember(entries) {
        entries.maxOfOrNull { e -> logLine(e).lineSequence().maxOf { it.length } } ?: 0
    }
    val contentWidth = with(LocalDensity.current) { (longest * charWidthPx).toDp() } + 16.dp
    // A line's height, for the wheel and the arrow keys.
    val linePx = remember(measurer) { measurer.measure("0", LogTextStyle).size.height.toFloat() } +
        with(LocalDensity.current) { 2.dp.toPx() }

    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // Scrolled by the wheel, the keys or a scrollbar: follows again once back at the bottom.
    val scrolled = { follow = !listState.canScrollForward }
    val toEnd = { follow = true; scope.launch { listState.scrollToItem(entries.lastIndex) }; Unit }
    // Focus on opening, so the keys work at once with a keyboard (desktop, web, a tablet's).
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val bottomBar = LocalBottomBarPadding.current
    BoxWithConstraints(modifier.background(LogColors.background)) {
        val viewportWidth = maxWidth
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .logKeys(hScroll, listState, linePx, columnPx = charWidthPx * 8, onScrolled = scrolled, onEnd = toEnd)
                .focusable()
                .wheelScroll(hScroll, listState, linePx, onScrolled = scrolled)
                .panBoth(hScroll, listState, onPanned = { focus.requestFocus(); scrolled() })
                .horizontalScroll(hScroll, enabled = false)
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = false,
                // The right and bottom leave room for the scrollbars.
                contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 20.dp, bottom = 20.dp + bottomBar),
                modifier = Modifier.width(max(contentWidth, viewportWidth)).fillMaxHeight()
            ) {
                itemsIndexed(entries, key = { i, _ -> firstKey + i }) { i, entry ->
                    // Striped by key, so a line keeps its stripe as older ones drop off.
                    val striped = (firstKey + i) % 2 == 1L
                    Text(
                        text = logLine(entry),
                        style = LogTextStyle,
                        color = LogColors.forLevel(entry.level),
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (striped) LogColors.stripe else Color.Transparent)
                            .padding(vertical = 1.dp)
                    )
                }
            }
        }
        LogScrollbars(hScroll, listState, bottomInset = bottomBar, onScrolled = scrolled)
    }
}

/**
 * Drags and flings [horizontal] and [vertical] together, in any direction, as a map pans.
 * Compose's own scrolling locks each drag to one axis, so both containers have their user
 * scrolling off and this moves them. A touch stops a fling. [onPanned] runs as a drag moves.
 */
@Composable
private fun Modifier.panBoth(
    horizontal: ScrollableState,
    vertical: ScrollableState,
    onPanned: () -> Unit
): Modifier {
    val fling = ScrollableDefaults.flingBehavior()
    val scope = rememberCoroutineScope()
    val flings = remember { mutableListOf<Job>() }
    val panned by rememberUpdatedState(onPanned)
    return pointerInput(horizontal, vertical, fling) {
        fun pan(delta: Offset) {
            horizontal.dispatchRawDelta(-delta.x)
            vertical.dispatchRawDelta(-delta.y)
            panned()
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            flings.forEach { it.cancel() }
            flings.clear()
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val start = awaitTouchSlopOrCancellation(down.id) { change, overSlop ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                pan(overSlop)
            } ?: return@awaitEachGesture
            val ended = drag(start.id) { change ->
                tracker.addPosition(change.uptimeMillis, change.position)
                pan(change.positionChange())
                change.consume()
            }
            if (!ended) return@awaitEachGesture
            val velocity = tracker.calculateVelocity()
            flings += scope.launch { horizontal.scroll { with(fling) { performFling(-velocity.x) } } }
            flings += scope.launch { vertical.scroll { with(fling) { performFling(-velocity.y) } } }
        }
    }
}
