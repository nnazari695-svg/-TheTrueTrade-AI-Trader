package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.alerts.AlertLinks
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalPanesFit
import com.codeskraps.freqdroid.feature.common.navigation.LocalRouteCanPop
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.MenuCommands
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

/**
 * Android's (and the web's) navigation: a Navigation 3 back stack with [MainShell] (the bottom
 * bar) at its root and every other route pushed over it ([StackEntry]), through the
 * [AppNavigator] content sees. Each entry has its own ViewModelStore, so a route's screen
 * models go when it's popped. iPhone has a native shell instead (`IosShell.kt`).
 *
 * On the web the main stack and the tab follow the browser's address and history
 * ([platformNavHistory], `BrowserNavHistory`): back and forward, a reload and a shared link work.
 *
 * First run is whether there are bots, observed: with none, the app is Add Bot on its own; the
 * first saved bot brings the bottom bar, and deleting the last one brings Add Bot back.
 */
@Composable
fun AppNavigation(
    /**
     * The widest the screens get; wider, they stay that wide in the middle, on a darker surface.
     * The web caps them (its screens were made for a phone); Android and iPhone fill the window.
     */
    maxContentWidth: Dp = Dp.Unspecified
) {
    val botDataSource: BotLocalDataSource = koinInject()
    // Trading bots and backtest servers from one flow: a bot moved from one to the other is never
    // in neither, which would send the app to Add Bot and lose its screens.
    val saved by remember { botDataSource.observeAllBots().map(SavedKinds::of).distinctUntilChanged() }
        .collectAsState(initial = null)
    // The Bots tab is that bot's screen (RouteContent's BotsTabContent), a workspace when wide.
    val homeIsBot by remember { botDataSource.observeBots().map { bots -> bots.count { it.isEnabled } == 1 }.distinctUntilChanged() }
        .collectAsState(initial = false)

    val kinds = saved
    when (kinds?.any) {
        null -> FreqDroidSpinner(Modifier.fillMaxSize())
        false -> key("setup") {
            // Not capped: on a wide screen Add Bot is the first run's welcome, two columns that cap themselves.
            RouteStack(listOf(StackEntry.of(AppRoute.BotSetup())), key = "setup")
        }
        true -> key("main") {
            // The web starts where the address (or the history entry) says, and follows it.
            val history = remember { platformNavHistory() }
            val start = remember { history?.start() }
            val selectedTab = rememberSaveable { mutableStateOf(kinds.startTab(start?.tab)) }
            // The last backtest server gone (or an address for a tab that isn't there): back to Bots.
            // On a tab change too: the browser's back can land on an entry from before it went.
            LaunchedEffect(kinds.backtest, selectedTab.value) { selectedTab.value = kinds.shownTab(selectedTab.value) }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Wide (Material's medium width and up: tablets, a landscape phone, a browser
                // window): a rail on the left, always there, instead of the floating bar.
                val wide = maxWidth >= RailMinWindowWidth
                // The room beside the rail, for a list and its detail and the bot workspace
                // (TwoPane.kt): a tablet in landscape, a desktop browser.
                val areaWidth = maxWidth - (if (wide) RailWidth else 0.dp)
                val panesFit = areaWidth >= TwoPaneMinWidth
                CompositionLocalProvider(LocalSelectedTab provides selectedTab, LocalMainTabs provides mainTabs(kinds.backtest), LocalWideShell provides wide, LocalPanesFit provides panesFit) {
                    RouteStack(
                        start?.entries ?: listOf(StackEntry.Main),
                        key = "main",
                        maxPaneWidth = maxContentWidth,
                        areaWidth = areaWidth,
                        tab = { selectedTab.value },
                        homeIsBot = { homeIsBot }
                    ) { navigator, backStack, stack ->
                        HandleDeepLinks(navigator, onShowBots = { selectedTab.value = MainTab.BOTS })
                        history?.Sync(backStack, selectedTab, tabKeepsDetail = { panesFit && isTabDetail(backStack, 1, selectedTab.value, homeIsBot) })
                        // Down to one bot (the others deleted or turned off), Bots is that bot's
                        // screen: the bot that was beside the list goes.
                        LaunchedEffect(homeIsBot, panesFit) {
                            if (homeIsBot && panesFit && backStack.getOrNull(1)?.route is AppRoute.Bot) backStack.removeAt(1)
                        }
                        Row(Modifier.fillMaxSize()) {
                            if (wide) {
                                MainRail(
                                    selected = selectedTab.value,
                                    settingsOpen = backStack.any { it.route == AppRoute.Settings },
                                    onSettings = { openSettings(backStack, navigator) },
                                    onSelect = { tab ->
                                        // From a pushed screen too: back to the tabs, on the one picked.
                                        // Bots or Pairs again: back to the list and the bot or chart beside it, under what that opened.
                                        if (panesFit && tab == selectedTab.value && isTabDetail(backStack, 1, tab, homeIsBot)) {
                                            while (backStack.size > 2) navigator.pop()
                                        } else {
                                            navigator.popToRoot()
                                            selectedTab.value = tab
                                        }
                                    }
                                )
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    // The rail took the start insets (a landscape phone's
                                    // cutout or navigation bar); top and bottom stay the screens'.
                                    .then(
                                        if (wide) Modifier.consumeWindowInsets(NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start))
                                        else Modifier
                                    )
                            ) { stack() }
                        }
                    }
                }
            }
        }
    }
}

/** Which kinds of bot are saved. */
internal data class SavedKinds(val trading: Boolean, val backtest: Boolean) {
    val any: Boolean get() = trading || backtest

    /** Where the app opens, [asked] being the address's tab: on Backtest when that's all there is. */
    fun startTab(asked: MainTab?): MainTab = when {
        asked == MainTab.BACKTEST && !backtest -> MainTab.BOTS
        backtest && !trading && (asked == null || asked == MainTab.BOTS) -> MainTab.BACKTEST
        else -> asked ?: MainTab.BOTS
    }

    /** [tab], or Bots when it's a Backtest tab that isn't there. */
    fun shownTab(tab: MainTab): MainTab = if (tab == MainTab.BACKTEST && !backtest) MainTab.BOTS else tab

    companion object {
        fun of(bots: List<Bot>) = SavedKinds(
            trading = bots.any { it.kind == BotKind.TRADING },
            backtest = bots.any { it.kind == BotKind.BACKTEST }
        )
    }
}

/** A back stack from [start], shown with [NavDisplay], with an [AppNavigator] on it for the content. */
@Composable
private fun RouteStack(
    start: List<StackEntry>,
    key: String,
    /** Each pane's widest ([PaneSceneStrategy]); unspecified fills the window. */
    maxPaneWidth: Dp = Dp.Unspecified,
    /** The stack's width, for two panes and the bot workspace; zero for one pane, always. */
    areaWidth: Dp = 0.dp,
    /** The bar's tab, for which details the tabs open ([isDetailOf]). */
    tab: () -> MainTab = { MainTab.BOTS },
    /** The Bots tab is a bot's screen (one enabled bot). */
    homeIsBot: () -> Boolean = { false },
    /** Draws around the stack: [AppNavigator], the stack itself, and the stack's [NavDisplay] to place. */
    frame: @Composable (AppNavigator, SnapshotStateList<StackEntry>, @Composable () -> Unit) -> Unit =
        { _, _, stack -> stack() }
) {
    val backStack = rememberSaveable(key, saver = BackStackSaver) { mutableStateListOf<StackEntry>().apply { addAll(start) } }
    val navigator = remember(backStack) { BackStackNavigator(backStack) }
    CompositionLocalProvider(LocalAppNavigator provides navigator) {
        // Read here, so a new tab (or one bot becoming the Bots tab) is a new strategy: Navigation 3
        // works the scenes out again only when the entries or the strategies change, and the same
        // [StackEntry.Main] is a workspace on Bots but a capped column on Pairs and Stats.
        val currentTab = tab()
        val currentHomeIsBot = homeIsBot()
        val scenes = remember(areaWidth, maxPaneWidth, backStack, navigator, currentTab, currentHomeIsBot) {
            PaneSceneStrategy(areaWidth, maxPaneWidth, backStack, navigator, { currentTab }, { currentHomeIsBot })
        }
        frame(navigator, backStack) {
            PaneDisplay(backStack, scenes, onBack = navigator::pop) { entry ->
                CompositionLocalProvider(LocalRouteCanPop provides (entry.id != backStack.first().id)) {
                    val route = entry.route
                    if (route == null) {
                        // Beside its own detail the tab is still what back acts on.
                        val stays = areaWidth >= TwoPaneMinWidth && backStack.size == 2 &&
                            isTabDetail(backStack, 1, currentTab, currentHomeIsBot)
                        MainShell(onTop = stays || entry.id == backStack.last().id)
                    } else RouteHost(route)
                }
            }
        }
    }
}

/** [backStack] drawn with [scenes], each entry's screen being [content]. */
@Composable
internal fun PaneDisplay(
    backStack: SnapshotStateList<StackEntry>,
    scenes: PaneSceneStrategy,
    onBack: () -> Unit,
    content: @Composable (StackEntry) -> Unit
) {
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        sceneStrategies = listOf(scenes),
        // No animation, as before Navigation 3: a screen replaces the last at once, on
        // push, back and a predictive-back swipe (NavDisplay's default is a fade).
        transitionSpec = { paneTransition(initialState, targetState) },
        popTransitionSpec = { paneTransition(initialState, targetState) },
        predictivePopTransitionSpec = { NoTransition },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = { entry ->
            NavEntry(entry, contentKey = entry.id, metadata = mapOf(STACK_ENTRY_KEY to entry)) { content(entry) }
        }
    )
}

private fun paneTransition(from: Scene<StackEntry>, to: Scene<StackEntry>): ContentTransform =
    if ((from.key == SharedSceneKey) == (to.key == SharedSceneKey)) NoTransition else PaneSwitchTransition

private val NoTransition = EnterTransition.None togetherWith ExitTransition.None

/**
 * When the window gets or loses the room for two panes: as [NoTransition] to the eye, but it takes
 * time. Navigation 3 draws an entry in only one of the scenes it knows, and forgets the others once
 * it sees a transition run and end, which it never does with [NoTransition]. The scenes of one
 * layout have the entries of the other's, so without this the old one kept them: after back (or
 * in the list pane, going wide) the screen was blank.
 */
private val PaneSwitchTransition = fadeIn(tween(durationMillis = 100), initialAlpha = 0.99f) togetherWith ExitTransition.None

/**
 * [content] at most [maxWidth] wide, in the middle, on the theme's background, with a slightly
 * darker surface either side. Unspecified: [content] fills it.
 */
@Composable
internal fun ContentColumn(maxWidth: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    if (maxWidth == Dp.Unspecified) {
        Box(modifier) { content() }
        return
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxHeight().widthIn(max = maxWidth).background(MaterialTheme.colorScheme.background)) {
            content()
        }
    }
}

/**
 * The ntfy and widget deep links: back to the Bots tab with nothing pushed, then the
 * notification list or the bot's screen on top.
 */
@Composable
private fun HandleDeepLinks(navigator: AppNavigator, onShowBots: () -> Unit) {
    val deepLinkStore: NtfyDeepLinkStore = koinInject()
    val pendingDeepLink by deepLinkStore.pending.collectAsState()
    val widgetDeepLinkStore: WidgetDeepLinkStore = koinInject()
    val pendingWidgetLink by widgetDeepLinkStore.pending.collectAsState()
    val botDataSource: BotLocalDataSource = koinInject()
    val alertLinks: AlertLinks = koinInject()
    val pendingAlertLink by alertLinks.pending.collectAsState()
    val menuCommands: MenuCommands = koinInject()
    val pendingCommand by menuCommands.pending.collectAsState()

    // The macOS app menu's Settings… (⌘,).
    LaunchedEffect(pendingCommand) {
        val command = pendingCommand ?: return@LaunchedEffect
        menuCommands.consume()
        when (command) {
            MenuCommands.Command.OpenSettings -> {
                navigator.popToRoot()
                navigator.push(AppRoute.Settings)
            }
        }
    }

    // An alert opened (a pop-up, the tray): its trade, or its bot.
    LaunchedEffect(pendingAlertLink) {
        val link = pendingAlertLink ?: return@LaunchedEffect
        alertLinks.consume()
        val bots = botDataSource.getEnabledBots()
        if (bots.none { it.id == link.botId }) return@LaunchedEffect
        navigator.popToRoot()
        onShowBots()
        // With one bot the Bots tab already is its screen.
        if (bots.size > 1) navigator.push(AppRoute.Bot(link.botId))
        link.tradeId?.let { navigator.push(AppRoute.TradeDetail(link.botId, it)) }
    }

    LaunchedEffect(pendingDeepLink) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        deepLinkStore.consume()
        when (link) {
            is NtfyDeepLink.Notifications -> {
                navigator.popToRoot()
                onShowBots()
                navigator.push(AppRoute.Notifications())
            }
        }
    }

    LaunchedEffect(pendingWidgetLink) {
        val link = pendingWidgetLink ?: return@LaunchedEffect
        widgetDeepLinkStore.consume()
        navigator.popToRoot()
        onShowBots()
        when (link) {
            is WidgetDeepLink.Summary -> Unit
            is WidgetDeepLink.BotComparison -> {
                val bots = botDataSource.getEnabledBots()
                // With one bot the Bots tab already is its screen.
                if (bots.size > 1 && bots.any { it.id == link.botId }) {
                    navigator.push(AppRoute.Bot(link.botId))
                }
            }
        }
    }
}
