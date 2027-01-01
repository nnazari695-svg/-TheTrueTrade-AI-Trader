package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleStartEffect
import com.codeskraps.freqdroid.domain.analytics.UsageStats
import org.koin.compose.koinInject

/**
 * Counts a page view of [page] each time its screen is shown: when it enters the composition
 * and whenever its host starts again. On iPhone a route stays composed under the native stack,
 * so without the lifecycle a screen returned to with Back, or after a tab switch or the app
 * coming back, was never counted again. Android's screens leave the composition when covered,
 * so they count on return either way.
 */
@Composable
fun TrackRoutePage(page: String?) {
    val usageStats: UsageStats = koinInject()
    LifecycleStartEffect(page) {
        page?.let(usageStats::trackPageView)
        onStopOrDispose { }
    }
}
