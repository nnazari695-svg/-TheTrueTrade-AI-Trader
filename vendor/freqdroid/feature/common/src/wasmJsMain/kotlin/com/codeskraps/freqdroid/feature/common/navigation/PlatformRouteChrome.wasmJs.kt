package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformRouteChrome(route: AppRoute, content: @Composable () -> Unit) {
    MaterialRouteChrome(route, content)
}
