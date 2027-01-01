package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/**
 * SwiftUI draws the bar from the published chrome (`IosShell.kt` installs the sink), so nothing
 * is drawn here. Every route runs to the screen's bottom edge (the Swift host ignores the bottom
 * safe area), so its bottom system inset is what covers its end: the floating tab bar and the
 * home indicator on a tab root, the home indicator on a pushed screen. Lists pad their end by it
 * and scroll under it, as native ones do. SwiftUI also ends the route at the keyboard, so its inset
 * counts as used: the content's imePadding() (for Android and the web) would leave that room twice.
 */
@Composable
actual fun PlatformRouteChrome(route: AppRoute, content: @Composable () -> Unit) {
    val bottom = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalBottomBarPadding provides bottom) {
        Box(Modifier.consumeWindowInsets(WindowInsets.ime), propagateMinConstraints = true) { content() }
    }
}
