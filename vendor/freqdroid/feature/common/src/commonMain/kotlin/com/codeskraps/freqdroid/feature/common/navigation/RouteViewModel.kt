package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koin.compose.getKoin

/**
 * A screen's model from Koin, kept in the [androidx.lifecycle.ViewModelStore] of the route
 * showing this content, so it lives as long as the route: on Android a Navigation 3 entry (each
 * tab root has a store of its own), on iPhone the route's native screen (cleared when SwiftUI
 * pops it). [tag] tells apart two models of the same type on one route (the Bots tab showing one
 * bot's screen keys it by bot).
 */
@Composable
inline fun <reified T : ViewModel> rememberViewModel(tag: String? = null): T {
    val koin = getKoin()
    return viewModel(key = tag?.let { "${T::class.simpleName}:$it" }) { koin.get<T>() }
}

/**
 * Whether the route showing this content has one under it to go back to: Android's Material bar
 * shows a back arrow then. False for a tab root and for first run's Add Bot.
 */
val LocalRouteCanPop = staticCompositionLocalOf { false }
