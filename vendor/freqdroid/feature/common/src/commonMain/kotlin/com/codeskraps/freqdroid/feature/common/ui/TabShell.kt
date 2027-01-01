package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.analytics.UsageStats
import org.koin.compose.koinInject

/**
 * How much of a screen's bottom is covered by what it runs under: on a tab, the bottom bar plus
 * the system navigation bar; on iPhone, a pushed screen's home indicator too (every iOS route is
 * full screen, `PlatformRouteChrome.ios.kt`). 0 on Android's pushed screens, whose Scaffold
 * applies the insets. Tab roots are full screen (see [tabRootWindowInsets]): a list pads its end
 * by this so it scrolls behind the bar and its last row can still clear it, and a chart that
 * fills the height stops above it.
 */
val LocalBottomBarPadding = staticCompositionLocalOf<Dp> { 0.dp }

/**
 * A tab root's Scaffold insets: none at the bottom, so the content runs behind the bottom bar
 * and the system navigation bar (it pads by [LocalBottomBarPadding] instead). Outside the tabs
 * (the same screen pushed), Scaffold's default.
 */
@Composable
fun tabRootWindowInsets(): WindowInsets =
    if (LocalBottomBarPadding.current > 0.dp) {
        ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    } else {
        ScaffoldDefaults.contentWindowInsets
    }

/** Android's floating tab bar: the pill's height, and its gap to the screen's bottom edge. */
val FloatingBarHeight: Dp = 60.dp
val FloatingBarMargin: Dp = 6.dp

/**
 * What the floating bar takes from a tab's content, without the system inset: the pill, the gap
 * under it, and the same again above it, so the last row clears it.
 */
val BottomBarHeight: Dp = FloatingBarHeight + FloatingBarMargin * 2

/**
 * Counts a page view of [page] each time it changes. For what isn't a pushed screen: the bottom
 * bar's tabs and the Stats tab's chips. Pushed screens are counted on the root navigator.
 */
@Composable
fun TrackPage(page: String?) {
    val usageStats: UsageStats = koinInject()
    LaunchedEffect(page) {
        page?.let(usageStats::trackPageView)
    }
}
