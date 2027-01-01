package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.Composable
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.PlatformRouteChrome
import com.codeskraps.freqdroid.feature.common.navigation.TrackRoutePage

/**
 * A route on screen, on every platform: counts its page view and draws the platform's chrome
 * around the route's content. The shell around it provides the [androidx.lifecycle.ViewModelStoreOwner]
 * that scopes the content's ViewModels: a back stack entry or a tab root on Android
 * ([AppNavigation], [MainShell]), the route's native screen on iPhone (`IosShell.kt`).
 */
@Composable
fun RouteHost(route: AppRoute) {
    TrackRoutePage(route.page)
    PlatformRouteChrome(route) { RouteContent(route) }
}
