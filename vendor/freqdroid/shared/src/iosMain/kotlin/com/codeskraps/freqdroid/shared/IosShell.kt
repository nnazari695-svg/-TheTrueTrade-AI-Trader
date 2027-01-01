package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.feature.common.ui.AppTheme
import com.codeskraps.freqdroid.feature.common.navigation.LocalSheetPresenter
import com.codeskraps.freqdroid.feature.common.navigation.SheetPresenter
import com.codeskraps.freqdroid.feature.common.navigation.SheetHeader
import com.codeskraps.freqdroid.feature.common.navigation.NativeSheetContent
import com.codeskraps.freqdroid.feature.common.navigation.NativeSheet
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLink
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLinkStore
import com.codeskraps.freqdroid.feature.bot.main.PaneRules
import com.codeskraps.freqdroid.feature.common.ui.PaneSplit
import com.codeskraps.freqdroid.feature.bot.main.Panes
import com.codeskraps.freqdroid.feature.bot.main.RouteHost
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLink
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLinkStore
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeHolder
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.ChromeMenu
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalChromeSink
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.navigation.LocalPanesFit
import com.codeskraps.freqdroid.feature.common.navigation.LocalTabVisit
import com.codeskraps.freqdroid.feature.common.navigation.LocalWorkspaceChart
import com.codeskraps.freqdroid.feature.common.navigation.WorkspaceChart
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.subtitleLine
import com.codeskraps.freqdroid.feature.common.theme.FreqDarkColorScheme
import com.codeskraps.freqdroid.feature.common.theme.FreqLightColorScheme
import com.codeskraps.freqdroid.feature.common.theme.ThemeMode
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.theme.withPrimary
import com.codeskraps.freqdroid.feature.common.ui.App
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.core.component.KoinComponent
import com.codeskraps.freqdroid.feature.common.lock.AppLock
import com.codeskraps.freqdroid.feature.common.lock.AppLockOverlay
import org.koin.core.component.inject
import platform.UIKit.UIViewController

/*
 * The iPhone's native shell, Kotlin side (docs/architecture.md → Navigation Flow; the pattern is
 * Hyprr's). SwiftUI (ContentView.swift) owns the tabs, a NavigationStack per tab and the bars;
 * each route's body is shared Compose, one ComposeUIViewController per route from
 * [makeRouteController]. What the content publishes with ProvideChrome goes to Swift as an
 * [IosChrome], and the content's pushes and pops go to Swift through a [BridgeNavigator].
 */

/** [AppNavigator] whose calls go to Swift, which changes the tab's NavigationStack path. */
class BridgeNavigator(
    private val onPush: (AppRoute) -> Unit,
    private val onPop: () -> Unit,
    private val onPopToRoot: () -> Unit
) : AppNavigator {
    override fun push(route: AppRoute) = onPush(route)
    override fun pop() = onPop()
    override fun popToRoot() = onPopToRoot()
}

/** [SheetPresenter] whose calls go to Swift, where the tab's `NavModel` holds the open sheets. */
class BridgeSheetPresenter(
    private val onPresent: (NativeSheet) -> Unit,
    private val onClose: (NativeSheet) -> Unit
) : SheetPresenter {
    override fun present(sheet: NativeSheet) = onPresent(sheet)
    override fun close(sheet: NativeSheet) = onClose(sheet)
}

/**
 * The controller inside a SwiftUI `.sheet`, with the content a screen gave `PlatformSheet`. It's
 * see-through, so the sheet's own background (Liquid Glass) shows. See [NativeSheetContent] for the
 * callbacks.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun makeSheetController(
    sheet: NativeSheet,
    navigator: BridgeNavigator,
    isExpanded: () -> Boolean,
    onStepUp: () -> Unit,
    onStepDown: () -> Unit,
    onHeader: (SheetHeader) -> Unit,
    onHeight: (Double) -> Unit
): UIViewController = ComposeUIViewController(configure = {
    opaque = false
    // SwiftUI already keeps the sheet's content above the keyboard; Compose would move it up again.
    onFocusBehavior = OnFocusBehavior.DoNothing
}) {
    AppTheme {
        CompositionLocalProvider(LocalAppNavigator provides navigator) {
            NativeSheetContent(sheet, isExpanded, onStepUp, onStepDown, onHeader, onHeight)
        }
    }
}

/**
 * App lock's screen (the PIN pad, Face ID's key, "Forgot PIN?"), shared Compose above the native
 * bars. The shell asks for Face ID as the app comes back (`ContentView.swift`), so this doesn't.
 */
fun makeLockController(): UIViewController = ComposeUIViewController {
    App {
        val koin = getKoin()
        val lock = remember { koin.get<AppLock>() }
        AppLockOverlay(lock, askOnResume = false)
    }
}

/**
 * The controller hosting one route's content. A Compose root of its own, themed by [App], with a
 * ViewModelStore of its own so the content's ViewModels live as long as the controller (they
 * go when SwiftUI pops it and the composition is disposed). [onChrome] gets the chrome only when what shows changed, and
 * its clicks always reach the content's newest handlers ([ChromeHolder]).
 */
@OptIn(ExperimentalComposeUiApi::class)
fun makeRouteController(
    route: AppRoute,
    navigator: BridgeNavigator,
    pane: IosPaneState,
    sheets: SheetPresenter,
    onChrome: (IosChrome) -> Unit
): UIViewController = ComposeUIViewController(configure = {
    // SwiftUI already ends the screen at the keyboard; Compose would lift it again, off a bare strip.
    onFocusBehavior = OnFocusBehavior.DoNothing
}) {
    App {
        val holder = remember { ChromeHolder { onChrome(it.toIos()) } }
        val models = remember { RouteModels() }
        DisposableEffect(models) { onDispose { models.viewModelStore.clear() } }
        // A detail's Chart of the workspace's bot shows on the workspace's chart (WorkspaceChart).
        val routeNavigator = remember(navigator, pane) {
            if (!pane.isDetail) navigator
            else object : AppNavigator by navigator {
                override fun push(route: AppRoute) {
                    if (route is AppRoute.Chart && pane.chart.chart.show(route.botId, route.pair)) return
                    navigator.push(route)
                }
            }
        }
        CompositionLocalProvider(
            LocalAppNavigator provides routeNavigator,
            LocalChromeSink provides holder::publish,
            LocalSheetPresenter provides sheets,
            LocalViewModelStoreOwner provides models,
            LocalPaneDetail provides pane.detail.value,
            LocalPanesFit provides pane.panesFit.value,
            LocalWorkspaceChart provides pane.chart.chart,
            LocalTabVisit provides pane.visit.value
        ) {
            RouteHost(route)
        }
    }
}

/**
 * iPad: one tab stack's link between the bot workspace and the detail beside it, as
 * `PaneScene` makes on Android and the web: the detail's Chart shows on the workspace's chart.
 * One per `NavModel`.
 */
class IosWorkspaceChart {
    internal val chart = WorkspaceChart()
}

/**
 * iPad: what a route's controller knows of the panes. [isDetail] for the pane beside a list;
 * for a list, [setDetail] gives what's beside it (null: nothing), so it marks the row that
 * opened it (`LocalPaneDetail`); [setPanesFit] whether there's room for one (`LocalPanesFit`).
 * Swift sets them when they change.
 */
class IosPaneState(internal val chart: IosWorkspaceChart, internal val isDetail: Boolean) {
    internal val detail = mutableStateOf<AppRoute?>(null)

    fun setDetail(route: AppRoute?) {
        if (detail.value != route) detail.value = route
    }

    internal val panesFit = mutableStateOf(false)

    fun setPanesFit(fit: Boolean) {
        if (panesFit.value != fit) panesFit.value = fit
    }

    internal val visit = mutableStateOf(0)

    /** Which visit to the tab this is (`LocalTabVisit`). */
    fun setVisit(number: Int) {
        if (visit.value != number) visit.value = number
    }
}

/** One route's ViewModels ([makeRouteController]). */
private class RouteModels : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** The tab roots and first run's route, named here so Swift needn't know the sealed members. */
object IosRoutes {
    fun bots(): AppRoute = AppRoute.Bots
    fun pairs(): AppRoute = AppRoute.Pairs
    fun stats(): AppRoute = AppRoute.Stats
    fun backtest(): AppRoute = AppRoute.Backtest
    fun addBot(): AppRoute = AppRoute.BotSetup()
}

/**
 * iPad's panes, for SwiftUI (ContentView.swift → NavModel): the rules Android and the web draw
 * with (`TwoPane.kt`), so a list opens the same details beside it on every platform. [tab] is
 * the tab's index (Bots 0, Pairs 1, Stats 2, Backtest 3), [list] null the tab's root, widths in points.
 */
object IosPanes {
    /**
     * A list's width beside [detail], and how far it can be dragged; [saved] is the width it was
     * dragged to (IosShellState.listWidth), 0 for none.
     */
    fun listSplit(areaWidth: Double, detail: AppRoute, saved: Double): IosPaneSplit =
        PaneRules.listSplit(areaWidth.toFloat(), detail, saved.toFloat().takeIf { it > 0f }).forSwift()

    /**
     * A detail's width beside the bot workspace, or beside the chart [list], and how far it can be
     * dragged; [saved] is the width it was dragged to (IosShellState.detailWidth), 0 for none.
     */
    fun detailSplit(areaWidth: Double, list: AppRoute?, saved: Double): IosPaneSplit =
        PaneRules.detailSplit(areaWidth.toFloat(), list, saved.toFloat().takeIf { it > 0f }).forSwift()

    /** How wide a stack must be for two panes. */
    val twoPaneMinWidth: Double get() = PaneRules.twoPaneMinWidth.toDouble()

    /** How wide a lone screen gets on iPad, in the middle, as on the web, unless it [fillsWidth]. */
    const val maxPaneWidth: Double = 840.0

    /** 0: [detail] covers [list]; 1: list and detail; 2: the bot workspace with the detail on its right. */
    fun panes(areaWidth: Double, list: AppRoute?, tab: Int, detail: AppRoute, homeIsBot: Boolean): Int =
        when (PaneRules.panes(areaWidth.toFloat(), list, tab, detail, homeIsBot)) {
            Panes.ONE -> 0
            Panes.LIST_AND_DETAIL -> 1
            Panes.WORKSPACE_AND_DETAIL -> 2
        }

    /**
     * Whether [detail], beside the tab's root, is the tab's own: always there, so without a close
     * button (a bot on Bots, a chart on Pairs).
     */
    fun isTabDetail(tab: Int, detail: AppRoute, homeIsBot: Boolean): Boolean =
        PaneRules.isTabDetail(tab, detail, homeIsBot)

    /**
     * Whether [route] (null: the tab's root) alone takes the whole width rather than
     * [maxPaneWidth]: the bot workspace, a chart, the Stats tab (charts too), and Add Bot, which
     * caps its welcome itself.
     */
    fun fillsWidth(areaWidth: Double, route: AppRoute?, tab: Int, homeIsBot: Boolean): Boolean =
        PaneRules.fillsWidth(areaWidth.toFloat(), route, tab, homeIsBot)
}

/** `PaneSplit` for Swift: a pane's width, and the least and most it can be dragged to when [resizable]. */
class IosPaneSplit(val width: Double, val min: Double, val max: Double, val resizable: Boolean)

private fun PaneSplit.forSwift(): IosPaneSplit {
    val width = size.value.toDouble()
    return IosPaneSplit(
        width = width,
        min = range?.start?.value?.toDouble() ?: width,
        max = range?.endInclusive?.value?.toDouble() ?: width,
        resizable = range != null
    )
}

// ── Chrome, flattened for Swift ──

/** A route's bar for SwiftUI: [ScreenChrome] with SF Symbols and plain lists. */
class IosChrome(
    val title: String,
    /** The second line before the dot (all of it when there's no dot): ScreenChrome.subtitleLine. */
    val subtitle: String?,
    /** ScreenChrome.subtitleDot as ARGB, 0 for none: a small dot after [subtitle]. */
    val subtitleDotArgb: Int,
    /** The second line after the dot. */
    val subtitleAfterDot: String?,
    /** [title] is a pair: SwiftUI draws the quote smaller and dimmed, as the app does. */
    val titleIsPair: Boolean,
    val barHidden: Boolean,
    /** ScreenChrome.barColor as ARGB, 0 for none (the screen's own background). */
    val barColorArgb: Int,
    val items: List<IosToolbarItem>
)

/**
 * A toolbar button ([entries] empty) or menu. [symbol] null shows [label] as text (a menu
 * without an icon). [badge] above 0 is a count on the button.
 */
class IosToolbarItem(
    val symbol: String?,
    val label: String,
    val badge: Int,
    val enabled: Boolean,
    val destructive: Boolean,
    val isMenu: Boolean,
    val entries: List<IosMenuEntry>,
    val onClick: () -> Unit
)

/** A menu entry; [dividerBefore] starts a new section. */
class IosMenuEntry(
    val label: String,
    val enabled: Boolean,
    val destructive: Boolean,
    val checked: Boolean,
    val dividerBefore: Boolean,
    val onClick: () -> Unit
)

private fun ScreenChrome.toIos(): IosChrome {
    val line = subtitleLine()
    return toIos(line?.before, line?.dot?.toArgb() ?: 0, line?.after)
}

private fun ScreenChrome.toIos(subtitle: String?, subtitleDotArgb: Int, subtitleAfterDot: String?) = IosChrome(
    title = title,
    subtitle = subtitle,
    subtitleDotArgb = subtitleDotArgb,
    subtitleAfterDot = subtitleAfterDot,
    titleIsPair = titleIsPair,
    barHidden = barHidden,
    barColorArgb = barColor?.toArgb() ?: 0,
    items = items.map { item ->
        when (item) {
            is ChromeAction -> IosToolbarItem(
                symbol = sfSymbolFor(item.icon),
                label = item.label,
                badge = item.badge.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                enabled = item.enabled,
                destructive = item.destructive,
                isMenu = false,
                entries = emptyList(),
                onClick = item.onClick
            )
            is ChromeMenu -> IosToolbarItem(
                symbol = item.icon?.let(::sfSymbolFor),
                label = item.label,
                badge = 0,
                enabled = true,
                destructive = false,
                isMenu = true,
                entries = item.items.map { entry ->
                    IosMenuEntry(
                        label = entry.label,
                        enabled = entry.enabled,
                        destructive = entry.destructive,
                        checked = entry.checked == true,
                        dividerBefore = entry.dividerBefore,
                        onClick = entry.onClick
                    )
                },
                onClick = {}
            )
        }
    }
)

/** The SF Symbol for a [ChromeIcon]; Android draws the Material icon (RouteChrome.kt). */
fun sfSymbolFor(icon: ChromeIcon): String = when (icon) {
    ChromeIcon.AmountsShown -> "eye"
    ChromeIcon.AmountsHidden -> "eye.slash"
    ChromeIcon.Add -> "plus"
    ChromeIcon.Chart -> "chart.bar.xaxis"
    ChromeIcon.Compare -> "square.split.2x1"
    ChromeIcon.Delete -> "trash"
    ChromeIcon.Download -> "square.and.arrow.down"
    ChromeIcon.Done -> "checkmark"
    ChromeIcon.Filter -> "line.3.horizontal.decrease.circle"
    ChromeIcon.More -> "ellipsis.circle"
    ChromeIcon.Notifications -> "bell"
    ChromeIcon.Pause -> "pause"
    ChromeIcon.Play -> "play"
    ChromeIcon.Timeframe -> "clock"
    ChromeIcon.PlotSettings -> "slider.horizontal.3"
    ChromeIcon.Refresh -> "arrow.clockwise"
    ChromeIcon.ScrollToBottom -> "arrow.down"
    ChromeIcon.Settings -> "gearshape"
    ChromeIcon.Trade -> "arrow.left.arrow.right"
}

// ── App state the shell follows ──

/**
 * What SwiftUI's shell follows outside any one route: whether there are bots (first run is Add
 * Bot alone), deep links (back to the Bots tab, then maybe a route on it) and the theme (the
 * native bars' light or dark and tint). Callbacks come on the main thread.
 */
class IosShellState : KoinComponent {
    private val bots: BotLocalDataSource by inject()
    private val uiPrefs: UiPrefs by inject()
    private val ntfyLinks: NtfyDeepLinkStore by inject()
    private val widgetLinks: WidgetDeepLinkStore by inject()
    private val appLock: AppLock by inject()
    private val scope = MainScope()

    /**
     * App lock: whether its screen shows (locked, or choosing a new PIN after a forgotten one),
     * whether App lock is on (the privacy cover while the app isn't active), and whether Face ID's
     * prompt is up (no cover under it).
     */
    fun observeLock(onChange: (showsLock: Boolean, enabled: Boolean, authenticating: Boolean) -> Unit) {
        scope.launch {
            combine(appLock.locked, appLock.choosingNewPin, appLock.enabled, appLock.authenticating) { l, c, e, a ->
                Triple(l || c, e, a)
            }.collect { (shows, enabled, authenticating) -> onChange(shows, enabled, authenticating) }
        }
    }

    /** Asks for Face ID, when it's on, and given, opens the app. */
    fun unlock() {
        scope.launch { appLock.unlockWithDevice() }
    }

    /** Locked now, read at once: the shell's first frame and its prompt decide on it. */
    fun lockedNow(): Boolean = appLock.locked.value

    /** App lock is on now (the privacy cover from the first frame). */
    fun lockEnabledNow(): Boolean = appLock.enabled.value

    /**
     * What's saved, as on Android (AppNavigation): whether anything is (false sends the app to
     * first-run Add Bot), whether a backtest server is (the Backtest tab), and whether that's all
     * there is (the app opens on it).
     */
    fun observeSaved(onChange: (any: Boolean, backtest: Boolean, onlyBacktest: Boolean) -> Unit) {
        scope.launch {
            bots.observeAllBots().map { list ->
                val backtest = list.any { it.kind == BotKind.BACKTEST }
                Triple(list.isNotEmpty(), backtest, backtest && list.none { it.kind == BotKind.TRADING })
            }.distinctUntilChanged().collect { (any, backtest, only) -> onChange(any, backtest, only) }
        }
    }

    /** Whether the Bots tab is the one enabled bot's screen, as on Android (AppNavigation). */
    fun observeHomeIsBot(onChange: (Boolean) -> Unit) {
        scope.launch {
            bots.observeBots().map { list -> list.count { it.isEnabled } == 1 }.distinctUntilChanged().collect(onChange)
        }
    }

    /**
     * A deep link to follow: show the Bots tab with nothing pushed, then push the route when not
     * null (the notification list, or a bot's screen when the tab doesn't already show it).
     */
    fun observeDeepLinks(onLink: (AppRoute?) -> Unit) {
        scope.launch {
            ntfyLinks.pending.collect { link ->
                if (link == null) return@collect
                ntfyLinks.consume()
                when (link) {
                    NtfyDeepLink.Notifications -> onLink(AppRoute.Notifications())
                }
            }
        }
        scope.launch {
            widgetLinks.pending.collect { link ->
                if (link == null) return@collect
                widgetLinks.consume()
                when (link) {
                    WidgetDeepLink.Summary -> onLink(null)
                    is WidgetDeepLink.BotComparison -> {
                        val enabled = bots.getEnabledBots()
                        // With one bot the Bots tab already is its screen.
                        onLink(
                            if (enabled.size > 1 && enabled.any { it.id == link.botId }) AppRoute.Bot(link.botId)
                            else null
                        )
                    }
                }
            }
        }
    }

    /**
     * The theme's mode ("SYSTEM", "LIGHT" or "DARK") whenever it or the primary colour changes;
     * Swift then asks [tintArgb] and [backgroundArgb] for the scheme it shows.
     */
    fun observeTheme(onChange: (String) -> Unit) {
        scope.launch {
            // Emits on a colour change too, with the same mode.
            combine(uiPrefs.themeMode, uiPrefs.primaryColor) { mode, _ -> mode }
                .collect { onChange(it.name) }
        }
    }

    /** The width the detail beside the bot workspace was dragged to, in points; 0 until it is, and to reset it. */
    var detailWidth: Double
        get() = uiPrefs.workspaceDetailWidth.value?.toDouble() ?: 0.0
        set(value) = uiPrefs.setWorkspaceDetailWidth(value.toFloat().takeIf { it > 0f })

    /** The same for a list beside its detail. */
    var listWidth: Double
        get() = uiPrefs.listPaneWidth.value?.toDouble() ?: 0.0
        set(value) = uiPrefs.setListPaneWidth(value.toFloat().takeIf { it > 0f })

    /** The primary colour shown in [dark] (or light) mode, as ARGB. */
    fun tintArgb(dark: Boolean): Int = scheme(dark).primary.toArgb()

    /** The app's background in [dark] (or light) mode, as ARGB, for what SwiftUI paints. */
    fun backgroundArgb(dark: Boolean): Int = scheme(dark).background.toArgb()

    private fun scheme(dark: Boolean) =
        (if (dark) FreqDarkColorScheme else FreqLightColorScheme).let { base ->
            uiPrefs.primaryColor.value?.let { base.withPrimary(it, dark) } ?: base
        }

    /** Whether the in-app choice forces dark, light, or follows the system (null). */
    fun forcedDark(): Boolean? = when (uiPrefs.themeMode.value) {
        ThemeMode.SYSTEM -> null
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}
