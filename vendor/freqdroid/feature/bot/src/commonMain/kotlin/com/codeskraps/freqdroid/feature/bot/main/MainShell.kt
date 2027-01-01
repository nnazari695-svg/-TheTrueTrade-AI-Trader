package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.codeskraps.freqdroid.feature.common.navigation.LocalTabVisit
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.imageVector
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidIcon
import com.codeskraps.freqdroid.feature.common.ui.BottomBarHeight
import com.codeskraps.freqdroid.feature.common.ui.FloatingBarHeight
import com.codeskraps.freqdroid.feature.common.ui.FloatingBarMargin
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/**
 * The bar's selected tab, kept by [AppNavigation] rather than [MainShell]: a deep link brings the
 * Bots tab back, and the web keeps the tab in the address.
 */
internal val LocalSelectedTab = staticCompositionLocalOf<MutableState<MainTab>> { mutableStateOf(MainTab.BOTS) }

/** From this window width the tabs are a rail on the left: Material's medium width class. */
internal val RailMinWindowWidth = 600.dp

/** What [MainRail] takes from the window: Material's rail and its divider. */
internal val RailWidth = 81.dp

/** The bottom bar's tabs and the route each one shows. */
internal enum class MainTab(val label: String, val icon: ImageVector, val route: AppRoute) {
    BOTS("Bots", FreqDroidIcon, AppRoute.Bots),
    PAIRS("Pairs", Icons.AutoMirrored.Filled.ShowChart, AppRoute.Pairs),
    STATS("Stats", Icons.Default.BarChart, AppRoute.Stats),

    /** Only while a backtest server is saved ([mainTabs]). */
    BACKTEST("Backtest", Icons.Default.Science, AppRoute.Backtest)
}

/** The tabs shown: Backtest is there only with a server for it. */
internal fun mainTabs(hasBacktestServer: Boolean): List<MainTab> =
    if (hasBacktestServer) MainTab.entries else MainTab.entries - MainTab.BACKTEST

/** [mainTabs] now, for the bar. */
internal val LocalMainTabs = staticCompositionLocalOf { mainTabs(hasBacktestServer = false) }

/**
 * Android's shell: a floating tab bar with Bots, Pairs, Stats and maybe Backtest ([FloatingTabBar]). The tab roots
 * ([AppRoute.isTabRoot]) are drawn here, each with a ViewModelStore of its own ([TabStores]);
 * every route they open is pushed on the back stack ([AppNavigation]), over the bar. (iPhone has
 * its own native shell, `IosShell.kt`.)
 *
 * The tabs are full screen: the bar floats over the content (lists scroll behind it) and slides
 * away while a list scrolls down. Back on another tab goes to Bots first. In a wide window
 * ([LocalWideShell]) there is no bar: [AppNavigation] puts [MainRail] beside the whole stack.
 */
@Composable
internal fun MainShell(onTop: Boolean = true) {
    var selectedTab by LocalSelectedTab.current
    val wide = LocalWideShell.current
    val navigator = LocalAppNavigator.current

    // Hide on the way down a list, show on the way up; always shown after a tab switch so a
    // hidden bar can't trap anyone on a tab.
    var barVisible by remember { mutableStateOf(true) }
    LaunchedEffect(selectedTab) { barVisible = true }
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -1f) barVisible = false
                else if (available.y > 1f) barVisible = true
                return Offset.Zero
            }
        }
    }

    // Only while the tabs are the top screen, or beside the tab's own detail (a wide window's Pairs
    // and its chart), which goes with the tab. Over anything else back closes that first, and this handler, composed after the stack's own,
    // would otherwise win.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = onTop && selectedTab != MainTab.BOTS,
        onBackCompleted = {
            navigator.popToRoot()
            selectedTab = MainTab.BOTS
        }
    )

    val tabStates = rememberSaveableStateHolder()
    val visit = rememberTabVisit(selectedTab)
    val tabStores = viewModel { TabStores() }
    // What the bar covers: the pill and its margins, over the system navigation bar. With the
    // rail nothing does, and the tabs take the insets as a pushed screen does.
    val barPadding = if (wide) 0.dp
    else BottomBarHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().nestedScroll(hideOnScroll)) {
            CompositionLocalProvider(LocalBottomBarPadding provides barPadding) {
                tabStates.SaveableStateProvider(selectedTab.name) {
                    // Each tab is its route, drawn here rather than pushed: the bar stays.
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides tabStores.owner(selectedTab),
                        LocalTabVisit provides visit
                    ) {
                        RouteHost(selectedTab.route)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = barVisible && !wide,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            FloatingTabBar(tabs = LocalMainTabs.current, selected = selectedTab, onSelect = { selectedTab = it })
        }
    }
}

/** [LocalTabVisit]: goes up when [tab] changes, also while a screen covered the tabs. */
@Composable
private fun rememberTabVisit(tab: MainTab): Int {
    var last by rememberSaveable { mutableStateOf(tab) }
    var visit by rememberSaveable { mutableIntStateOf(0) }
    if (last != tab) {
        last = tab
        visit++
    }
    return visit
}

/**
 * A ViewModelStore per tab, kept in the bottom bar's own entry: a tab's ViewModels survive
 * switching tabs (and pushing over the bar), and go with the bar.
 */
internal class TabStores : ViewModel() {
    private val owners = mutableMapOf<MainTab, ViewModelStoreOwner>()

    fun owner(tab: MainTab): ViewModelStoreOwner = owners.getOrPut(tab) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }

    override fun onCleared() {
        owners.values.forEach { it.viewModelStore.clear() }
    }
}

/** A tab's width in the floating bar when there's room, the gap between tabs, and the bar's own padding. */
internal val FloatingTabWidth = 96.dp
private val FloatingTabGap = 2.dp
private val FloatingBarPadding = 4.dp

/** The least the floating bar leaves on each side of the screen. */
private val FloatingBarSideMargin = 8.dp

/** Each of [count] tabs' width on a screen [available] wide: four don't fit a phone at full width. */
internal fun floatingTabWidth(available: Dp, count: Int): Dp {
    val room = available - (FloatingBarSideMargin + FloatingBarPadding) * 2 - FloatingTabGap * (count - 1)
    return minOf(FloatingTabWidth, room / count)
}

/**
 * The tabs as a floating pill, like iPhone's tab bar (and Telegram's Android one) but opaque:
 * a lighter pill behind the selected tab, icon over label. The pill is one shape that slides
 * to the tab picked, rather than one per tab fading in and out. The bar sits
 * [FloatingBarMargin] above the system navigation bar, centred, as wide as its tabs.
 */
@Composable
private fun FloatingTabBar(tabs: List<MainTab>, selected: MainTab, onSelect: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    BoxWithConstraints(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(bottom = FloatingBarMargin),
        contentAlignment = Alignment.Center
    ) {
        val tabWidth = floatingTabWidth(maxWidth, tabs.size)
        val indicatorX by animateDpAsState(
            targetValue = (tabWidth + FloatingTabGap) * tabs.indexOf(selected).coerceAtLeast(0),
            animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
        )
        Surface(
            shape = CircleShape,
            // A step up from the background: white in light mode, the next slate in dark.
            color = if (dark) colors.surfaceContainer else colors.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.08f)),
            shadowElevation = 8.dp
        ) {
            Box(modifier = Modifier.height(FloatingBarHeight).padding(FloatingBarPadding)) {
                Box(
                    modifier = Modifier
                        .offset(x = indicatorX)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.14f))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(FloatingTabGap)) {
                    tabs.forEach { tab ->
                        FloatingTabItem(tab = tab, width = tabWidth, selected = tab == selected, onClick = { onSelect(tab) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingTabItem(tab: MainTab, width: Dp, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content by animateColorAsState(
        if (selected) colors.primary else colors.onSurface.copy(alpha = 0.6f)
    )
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(tab.icon, contentDescription = null, tint = content)
        Text(
            tab.label,
            color = content,
            fontSize = 11.sp,
            // Not the theme's 24sp body line, which left a gap under the icon.
            lineHeight = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * The tabs as a navigation rail, for a wide window: beside every screen, pushed ones included,
 * on the floating bar's colours. [onSelect] goes back to the tabs, on the one picked. Under them
 * Settings, a pushed screen ([openSettings]), lit instead of the tab while it's open.
 */
@Composable
internal fun MainRail(selected: MainTab, settingsOpen: Boolean, onSelect: (MainTab) -> Unit, onSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    Row {
        NavigationRail(containerColor = if (dark) colors.surfaceContainer else colors.surfaceContainerLowest) {
            Spacer(Modifier.height(8.dp))
            LocalMainTabs.current.forEach { tab ->
                RailItem(tab.label, tab.icon, selected = tab == selected && !settingsOpen, onClick = { onSelect(tab) })
            }
            RailItem("Settings", ChromeIcon.Settings.imageVector, selected = settingsOpen, onClick = onSettings)
        }
        VerticalDivider(color = colors.onSurface.copy(alpha = 0.08f))
    }
}

@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium) },
        colors = NavigationRailItemDefaults.colors(
            selectedIconColor = colors.primary,
            selectedTextColor = colors.primary,
            indicatorColor = colors.primary.copy(alpha = 0.14f),
            unselectedIconColor = colors.onSurface.copy(alpha = 0.6f),
            unselectedTextColor = colors.onSurface.copy(alpha = 0.6f)
        )
    )
}

/**
 * The rail's Settings: over what's open, so back returns to it; when Settings is on the stack
 * already, back to it from what it opened.
 */
internal fun openSettings(backStack: List<StackEntry>, navigator: AppNavigator) {
    val index = backStack.indexOfFirst { it.route == AppRoute.Settings }
    if (index < 0) navigator.push(AppRoute.Settings)
    else while (backStack.size > index + 1) navigator.pop()
}
