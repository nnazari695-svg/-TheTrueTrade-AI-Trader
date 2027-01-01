package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneStaysOpen
import com.codeskraps.freqdroid.feature.common.navigation.LocalWorkspaceChart
import com.codeskraps.freqdroid.feature.common.navigation.WorkspaceChart
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceDetailWidth
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinChartWidth
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidthBesideDetail
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidth
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.ui.PaneSplit
import com.codeskraps.freqdroid.feature.common.ui.ResizablePanes
import com.codeskraps.freqdroid.feature.common.ui.workspaceDetailSplit
import org.koin.compose.koinInject

/**
 * Whether [detail] opens beside [list] when there's room for two panes: a list and what one of
 * its rows opens. [list] null is the tabs ([MainShell]) on [tab].
 */
internal fun isDetailOf(list: AppRoute?, tab: MainTab, detail: AppRoute): Boolean = when (list) {
    // The bot list opens a bot; with one bot the tab is that bot's screen, which opens trades and charts.
    null -> when (tab) {
        MainTab.BOTS -> detail is AppRoute.Bot || detail.opensFromABot
        MainTab.PAIRS -> detail is AppRoute.Chart
        MainTab.BACKTEST -> detail is AppRoute.BacktestResult || detail is AppRoute.BacktestCompare || detail is AppRoute.BacktestNew ||
            detail is AppRoute.BacktestCandles
        MainTab.STATS -> false
    }
    is AppRoute.Bot -> detail.opensFromABot
    // The order form beside the chart it was opened from.
    is AppRoute.Chart -> detail is AppRoute.Trade
    is AppRoute.Notifications -> detail is AppRoute.TradeDetail
    AppRoute.Settings -> detail == AppRoute.ManageBots || detail == AppRoute.NtfySettings ||
        detail == AppRoute.BotChannels || detail == AppRoute.ColourSettings
    else -> false
}

/**
 * Whether [detail], opened from the root of [tab], is that tab's own, which a wide window always
 * shows beside the list (`KeepDetailOpen`): a bot on Bots, a chart on Pairs. It has no back, and
 * back leaves the tab instead of closing it. Not with one bot ([homeIsBot]): Bots is that bot's screen.
 */
internal fun isTabDetail(tab: MainTab, detail: AppRoute?, homeIsBot: Boolean): Boolean = when (tab) {
    MainTab.BOTS -> detail is AppRoute.Bot && !homeIsBot
    MainTab.PAIRS -> detail is AppRoute.Chart
    MainTab.STATS, MainTab.BACKTEST -> false
}

// Not the logs: their long lines want the whole window, never a pane (fillsWidth).
private val AppRoute.opensFromABot: Boolean
    get() = this is AppRoute.TradeDetail || this is AppRoute.Chart || this is AppRoute.BotConfig ||
        // The workspace chart's order button: the form beside the chart.
        this is AppRoute.Trade

/**
 * Whether [route] is a bot's screen, which is the bot workspace when it has the room: a bot, or
 * the Bots tab when it's the one bot's screen ([homeIsBot]).
 */
internal fun isBotScreen(route: AppRoute?, tab: MainTab, homeIsBot: Boolean): Boolean =
    route is AppRoute.Bot || (route == null && tab == MainTab.BOTS && homeIsBot)

/** How wide the stack's area must be for the bot workspace with a trade beside it. */
internal val WorkspaceWithDetailMinWidth = BotWorkspaceMinWidthBesideDetail + 1.dp + BotWorkspaceDetailWidth

/** How wide the stack's area must be for a chart with the order form on its right. */
internal val ChartWithDetailMinWidth = BotWorkspaceMinChartWidth + 1.dp + BotWorkspaceDetailWidth


/**
 * The list pane's width beside a detail until it's dragged ([listSplit]). The widths below that
 * decide the layout count with this one.
 */
internal val ListPaneWidth = 400.dp

/** The list pane's narrowest (a small phone's width) and widest. */
private val ListPaneMinWidth = 320.dp
private val ListPaneMaxWidth = 480.dp

/** How wide the stack's area must be for a bot beside the bot list to be the whole workspace. */
internal val ListAndWorkspaceMinWidth = ListPaneWidth + 1.dp + BotWorkspaceMinWidth

/**
 * The narrowest the detail pane gets: below this (and [ListPaneWidth]) a detail is full width.
 * As wide as a detail beside the workspace, which every detail fits; it lets the opened iPhone
 * Duo (about 867 pt beside its tab column) have two panes.
 */
private val MinDetailPaneWidth = BotWorkspaceDetailWidth

/** How wide the stack's area must be for two panes. */
internal val TwoPaneMinWidth = ListPaneWidth + MinDetailPaneWidth

/** The [StackEntry] of a [NavEntry] made by [RouteStack], in its metadata. */
internal const val STACK_ENTRY_KEY = "freqdroid.stackEntry"

/**
 * How the stack is drawn: its top route alone, or, with room for two panes ([areaWidth] at least
 * [TwoPaneMinWidth]) and the top route a detail of the one under it ([isDetailOf]), both side by
 * side. The stack doesn't change: back closes the detail, unless it's the tab's own ([isTabDetail]),
 * which stays. Each pane is at most [maxPaneWidth] wide (the list as [listSplit] says), centred
 * ([ContentColumn]).
 *
 * In the list pane, a row that opens another detail replaces the one shown, and back leaves the
 * list ([ListPaneNavigator]).
 *
 * A bot's screen ([isBotScreen]) with [BotWorkspaceMinWidth] is the bot workspace, as wide as the
 * area allows; with [WorkspaceWithDetailMinWidth], what it opens shows on its right, as wide as
 * [detailSplit] says ([BotWorkspaceDetailWidth] until it's dragged), and the workspace stays (a chart opens beside the bot's screen
 * as a list, as the workspace has its own).
 */
internal class PaneSceneStrategy(
    private val areaWidth: Dp,
    private val maxPaneWidth: Dp,
    private val backStack: SnapshotStateList<StackEntry>,
    private val navigator: AppNavigator,
    private val tab: () -> MainTab,
    private val homeIsBot: () -> Boolean = { false },
) : SceneStrategy<StackEntry> {

    override fun SceneStrategyScope<StackEntry>.calculateScene(entries: List<NavEntry<StackEntry>>): Scene<StackEntry>? {
        val detail = entries.lastOrNull() ?: return null
        val list = entries.getOrNull(entries.lastIndex - 1)
        val detailEntry = detail.stackEntry
        val listEntry = list?.stackEntry
        val detailRoute = detailEntry?.route
        if (list != null && listEntry != null && detailRoute != null) {
            val panes = panesFor(areaWidth, listEntry.route, tab(), detailRoute, homeIsBot())
            if (panes != Panes.ONE) {
                val stays = listEntry.route == null && isTabDetail(tab(), detailRoute, homeIsBot())
                return PaneScene(
                    list = list,
                    detail = detail,
                    // Nothing to go back to: back is the tabs' (MainShell) or leaves the app.
                    previousEntries = if (stays) emptyList() else entries.dropLast(1),
                    stays = stays,
                    listStays = isTabDetail(entries.mapNotNull { it.stackEntry }, entries.lastIndex - 1, tab(), homeIsBot()),
                    listNavigator = ListPaneNavigator(backStack, navigator, listEntry, tab, homeIsBot),
                    maxPaneWidth = if (detailFillsWidth(areaWidth, listEntry.route, detailRoute)) Dp.Unspecified else maxPaneWidth,
                    workspace = panes == Panes.WORKSPACE_AND_DETAIL,
                    shared = true,
                )
            }
        }
        val fills = detailEntry != null && fillsWidth(areaWidth, detailEntry.route, tab(), homeIsBot())
        return PaneScene(
            list = detail,
            previousEntries = entries.dropLast(1),
            maxPaneWidth = if (fills) Dp.Unspecified else maxPaneWidth,
            shared = areaWidth >= TwoPaneMinWidth,
        )
    }
}

/** How a list and what it opened are drawn ([panesFor]). */
enum class Panes {
    /** The detail alone, over the list. */
    ONE,
    /** The list ([listSplit]), the detail beside it. */
    LIST_AND_DETAIL,
    /** The list is the bot workspace; the detail is on its right ([detailSplit]). */
    WORKSPACE_AND_DETAIL,
}

/**
 * How [detail], opened from [list] (null: the tabs, on [tab]), is drawn in [areaWidth]: beside
 * it when there's room for two panes and it's that list's detail ([isDetailOf]), and with the
 * workspace staying when the list is a bot's screen with [WorkspaceWithDetailMinWidth].
 */
internal fun panesFor(areaWidth: Dp, list: AppRoute?, tab: MainTab, detail: AppRoute, homeIsBot: Boolean): Panes {
    if (areaWidth < TwoPaneMinWidth || !isDetailOf(list, tab, detail)) return Panes.ONE
    // A chart is the wide one: the form on its right, or the form alone (a chart in the list's 400 dp is no chart).
    if (list is AppRoute.Chart) return if (areaWidth >= ChartWithDetailMinWidth) Panes.WORKSPACE_AND_DETAIL else Panes.ONE
    // The one bot's Bots tab is that bot's screen already (an address or a notification can push it).
    if (detail is AppRoute.Bot && isBotScreen(list, tab, homeIsBot)) return Panes.ONE
    // A chart beside the workspace's own chart would be two: that's the bot's screen as a list.
    val workspace = areaWidth >= WorkspaceWithDetailMinWidth && detail !is AppRoute.Chart &&
        isBotScreen(list, tab, homeIsBot)
    return if (workspace) Panes.WORKSPACE_AND_DETAIL else Panes.LIST_AND_DETAIL
}

/**
 * How wide the detail beside [list] (null: the tabs) is in [Panes.WORKSPACE_AND_DETAIL], and how
 * far it can be dragged: the workspace keeps its narrowest, or the chart when [list] is one.
 */
internal fun detailSplit(areaWidth: Dp, list: AppRoute?, saved: Dp?): PaneSplit = workspaceDetailSplit(
    width = areaWidth,
    besideMin = if (list is AppRoute.Chart) BotWorkspaceMinChartWidth else BotWorkspaceMinWidthBesideDetail,
    saved = saved
)

/**
 * How wide the list beside [detail] is in [Panes.LIST_AND_DETAIL], and how far it can be dragged,
 * in [room] for both. The detail keeps its narrowest, and a bot the layout it has with the list at
 * [ListPaneWidth]: the workspace doesn't come or go while the divider moves.
 */
internal fun listSplit(room: Dp, detail: AppRoute?, saved: Dp?): PaneSplit {
    val isBot = detail is AppRoute.Bot
    val workspace = isBot && room >= ListAndWorkspaceMinWidth
    val detailMin = if (workspace) BotWorkspaceMinWidth else MinDetailPaneWidth
    // A bot that isn't the workspace stays under its width.
    val min = if (isBot && !workspace) maxOf(ListPaneMinWidth, room - BotWorkspaceMinWidth) else ListPaneMinWidth
    return PaneSplit.of(
        min = min,
        max = minOf(ListPaneMaxWidth, room - 1.dp - detailMin),
        default = ListPaneWidth,
        saved = saved
    )
}

/** Whether [route] (null: the tab's root) alone in [areaWidth] is the bot workspace, so it isn't capped. */
internal fun isWorkspace(areaWidth: Dp, route: AppRoute?, tab: MainTab, homeIsBot: Boolean): Boolean =
    areaWidth >= BotWorkspaceMinWidth && isBotScreen(route, tab, homeIsBot)

/**
 * Whether [route] (null: the tab's root) alone takes the whole width rather than the cap: the bot
 * workspace, a chart, the Stats tab and a backtest (charts too) and Add Bot, which caps its welcome itself. The
 * iPad's rule too (`IosPanes.fillsWidth`).
 */
internal fun fillsWidth(areaWidth: Dp, route: AppRoute?, tab: MainTab, homeIsBot: Boolean): Boolean =
    isWorkspace(areaWidth, route, tab, homeIsBot) || route is AppRoute.Chart || route is AppRoute.BotSetup ||
        route is AppRoute.Logs || route is AppRoute.BacktestResult || route is AppRoute.BacktestCompare ||
        route is AppRoute.BacktestChart ||
        (route == null && tab == MainTab.STATS)

/**
 * Whether [detail] beside [list] (null: the tabs) isn't capped: a chart or a backtest, which fill the width
 * alone too, and a bot beside the bot list when it has the room to be the whole workspace (the
 * iPad's detail beside a list is never capped).
 */
internal fun detailFillsWidth(areaWidth: Dp, list: AppRoute?, detail: AppRoute): Boolean =
    detail is AppRoute.Chart || detail is AppRoute.BacktestResult || detail is AppRoute.BacktestCompare ||
        (list == null && detail is AppRoute.Bot && areaWidth >= ListAndWorkspaceMinWidth)

/**
 * The pane rules for a shell that draws the panes itself: the iPhone app's SwiftUI shell on iPad
 * (`IosPanes` in `:shared`). [tab] is the tab's index (Bots, Pairs, Stats, Backtest); widths are in dp
 * (points on iOS).
 */
object PaneRules {
    val twoPaneMinWidth: Float get() = TwoPaneMinWidth.value

    fun panes(areaWidth: Float, list: AppRoute?, tab: Int, detail: AppRoute, homeIsBot: Boolean): Panes =
        panesFor(areaWidth.dp, list, MainTab.entries[tab], detail, homeIsBot)

    /** The detail's width and range beside the workspace or a chart; [saved] null until it's dragged. */
    fun detailSplit(areaWidth: Float, list: AppRoute?, saved: Float?): PaneSplit =
        detailSplit(areaWidth.dp, list, saved?.dp)

    /** The list's width and range beside [detail]; [saved] null until it's dragged. */
    fun listSplit(areaWidth: Float, detail: AppRoute, saved: Float?): PaneSplit =
        listSplit(areaWidth.dp, detail, saved?.dp)

    fun isTabDetail(tab: Int, detail: AppRoute, homeIsBot: Boolean): Boolean =
        isTabDetail(MainTab.entries[tab], detail, homeIsBot)

    fun isWorkspace(areaWidth: Float, route: AppRoute?, tab: Int, homeIsBot: Boolean): Boolean =
        isWorkspace(areaWidth.dp, route, MainTab.entries[tab], homeIsBot)

    fun fillsWidth(areaWidth: Float, route: AppRoute?, tab: Int, homeIsBot: Boolean): Boolean =
        fillsWidth(areaWidth.dp, route, MainTab.entries[tab], homeIsBot)
}

private val NavEntry<StackEntry>.stackEntry: StackEntry? get() = metadata[STACK_ENTRY_KEY] as? StackEntry

/**
 * [list] alone, at most [maxPaneWidth] wide in the middle, or with [detail] beside it. With
 * [workspace], the list is the bot workspace, taking what the detail ([detailSplit])
 * leaves, with a divider to drag, and nothing is capped.
 *
 * [key] is [SharedSceneKey] for every scene where there's room for two panes, so they are one
 * scene to Navigation 3, which changes in place (without the push animation). Navigation 3 lets
 * only one scene draw an entry that two scenes have, and it chose the wrong one when an entry
 * moved between scenes (the bot, from the list's detail pane to the list pane beside its trade;
 * the list after a screen pushed over list and detail was popped): that pane was empty. A narrow
 * window has one pane, so no two scenes share an entry: each is keyed by its entry.
 *
 * A window that crosses from one to the other does have two scenes with the same entries, until
 * Navigation 3 forgets the old one ([PaneSwitchTransition]).
 */
private class PaneScene(
    val list: NavEntry<StackEntry>,
    override val previousEntries: List<NavEntry<StackEntry>>,
    val maxPaneWidth: Dp,
    val detail: NavEntry<StackEntry>? = null,
    val listNavigator: AppNavigator? = null,
    val workspace: Boolean = false,
    /** Whether this is one of the scenes in room for two panes, which all share [SharedSceneKey]. */
    val shared: Boolean = false,
    /** The detail is the tab's own ([isTabDetail]): it has no back. */
    val stays: Boolean = false,
    /** The list is (a bot with its trade beside it): no back either, the detail's own does that. */
    val listStays: Boolean = false,
) : Scene<StackEntry> {
    override val key: Any = if (shared) SharedSceneKey else list.contentKey
    override val entries: List<NavEntry<StackEntry>> = listOfNotNull(list, detail)
    override val content: @Composable () -> Unit = {
        if (detail == null) {
            ContentColumn(maxPaneWidth, Modifier.fillMaxSize()) { list.Content() }
        } else {
            val total = if (maxPaneWidth == Dp.Unspecified || workspace) Dp.Unspecified else ListPaneWidth + 1.dp + maxPaneWidth
            ContentColumn(total, Modifier.fillMaxSize()) {
                // The workspace's chart shows the pair a trade's Chart asks for (WorkspaceDetailNavigator).
                val chart = if (workspace) remember { WorkspaceChart() } else null
                val navigator = LocalAppNavigator.current
                val detailNavigator = remember(navigator, chart) {
                    if (chart == null) navigator else WorkspaceDetailNavigator(navigator, chart)
                }
                val uiPrefs: UiPrefs = koinInject()
                val detailWidth = uiPrefs.workspaceDetailWidth.collectAsState().value
                val listWidth = uiPrefs.listPaneWidth.collectAsState().value
                CompositionLocalProvider(LocalWorkspaceChart provides chart) {
                    // The same panes for a list and for the workspace, so one can become the other in place.
                    ResizablePanes(
                        orientation = Orientation.Horizontal,
                        split = { room ->
                            if (workspace) detailSplit(room, list.stackEntry?.route, detailWidth?.dp).ofTheOther(room)
                            else listSplit(room, detail.stackEntry?.route, listWidth?.dp)
                        },
                        onResize = { size, room ->
                            if (workspace) uiPrefs.setWorkspaceDetailWidth(size?.let { (room - 1.dp - it).value })
                            else uiPrefs.setListPaneWidth(size?.value)
                        },
                        label = if (workspace) "Resize the pane on the right" else "Resize the list",
                        modifier = Modifier.fillMaxSize(),
                        first = {
                            CompositionLocalProvider(
                                LocalAppNavigator provides (listNavigator ?: navigator),
                                LocalPaneDetail provides detail.stackEntry?.route,
                                LocalPaneStaysOpen provides listStays
                            ) { list.Content() }
                        },
                        second = {
                            CompositionLocalProvider(
                                LocalAppNavigator provides detailNavigator,
                                LocalPaneStaysOpen provides stays
                            ) { detail.Content() }
                        }
                    )
                }
            }
        }
    }

    override fun equals(other: Any?) =
        other is PaneScene && other.list.contentKey == list.contentKey && other.detail?.contentKey == detail?.contentKey &&
            other.maxPaneWidth == maxPaneWidth && other.workspace == workspace && other.shared == shared &&
            other.stays == stays && other.listStays == listStays

    override fun hashCode() = listOf(list.contentKey, detail?.contentKey, maxPaneWidth, workspace, shared, stays, listStays).hashCode()
}

/**
 * The navigator of the pane beside the bot workspace: a chart of the workspace's bot (a trade's
 * Chart) shows on the workspace's chart, which is already there, instead of covering both.
 */
internal class WorkspaceDetailNavigator(
    private val navigator: AppNavigator,
    private val chart: WorkspaceChart,
) : AppNavigator by navigator {
    override fun push(route: AppRoute) {
        if (route is AppRoute.Chart && chart.show(route.botId, route.pair)) return
        navigator.push(route)
    }
}

/** Whether [index] on [backStack] is the tab's own detail ([isTabDetail]), over the tab's root. */
internal fun isTabDetail(backStack: List<StackEntry>, index: Int, tab: MainTab, homeIsBot: Boolean): Boolean =
    index == 1 && isTabDetail(tab, backStack.getOrNull(index)?.route, homeIsBot)

/** [PaneScene.key] of every scene in room for two panes. */
internal const val SharedSceneKey = "freqdroid.panes"

/**
 * The list pane's navigator. A detail it opens replaces the one beside it (the stack goes from
 * list + detail to list + the new detail), and back leaves the list, detail and all. Anything
 * else is pushed on top as usual.
 *
 * A tab's own detail ([isTabDetail]) with something beside it is the exception (a bot with a trade,
 * the Pairs tab's chart with the order form): its back closes that, which brings the tab's list
 * back beside the same bot or chart.
 */
internal class ListPaneNavigator(
    private val backStack: SnapshotStateList<StackEntry>,
    private val navigator: AppNavigator,
    private val list: StackEntry,
    private val tab: () -> MainTab,
    private val homeIsBot: () -> Boolean = { false },
) : AppNavigator {
    private val listIndex get() = backStack.indexOfFirst { it.id == list.id }

    override fun push(route: AppRoute) {
        val index = listIndex
        if (index >= 0 && isDetailOf(list.route, tab(), route)) {
            while (backStack.size > index + 1) backStack.removeAt(backStack.lastIndex)
        }
        navigator.push(route)
    }

    override fun pop() {
        val index = listIndex
        if (index <= 0 || isTabDetail(backStack, index, tab(), homeIsBot())) return navigator.pop()
        while (backStack.size > index) backStack.removeAt(backStack.lastIndex)
    }

    override fun popToRoot() = navigator.popToRoot()
}
