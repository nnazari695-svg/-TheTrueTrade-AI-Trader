package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable

// Material bars, as on Android and the web; only iPhone has native ones.
@Composable
actual fun PlatformRouteChrome(route: AppRoute, content: @Composable () -> Unit) {
    MaterialRouteChrome(route, content)
}
