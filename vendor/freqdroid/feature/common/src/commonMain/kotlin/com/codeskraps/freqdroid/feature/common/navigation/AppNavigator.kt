package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How content moves between screens, on every platform: `LocalAppNavigator.current.push(
 * AppRoute.Chart(botId, pair))`. Content never touches the back stack or SwiftUI.
 *
 * - Android: `BackStackNavigator` (`push` adds a `StackEntry` to the Navigation 3 back stack).
 * - iPhone: calls into Swift, which appends to or pops the tab's `NavigationStack` path.
 *
 * `pop` on a root does nothing.
 */
interface AppNavigator {
    fun push(route: AppRoute)
    fun pop()
    fun popToRoot()
}

/** Provided by each platform's shell around every route's content. */
val LocalAppNavigator = staticCompositionLocalOf<AppNavigator> {
    error("LocalAppNavigator isn't provided: the platform shell must wrap content in it")
}
