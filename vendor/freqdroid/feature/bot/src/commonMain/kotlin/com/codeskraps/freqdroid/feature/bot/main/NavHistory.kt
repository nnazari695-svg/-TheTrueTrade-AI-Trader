package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList

/**
 * A platform's own history around [AppNavigation]'s main stack: the browser's on the web
 * (`BrowserNavHistory`), none on Android, whose stack is saved with the activity.
 */
internal interface NavHistory {
    /** Where the main stack starts. */
    fun start(): NavSnapshot

    /** Keeps the history and [backStack] / [tab] in step while the main stack is shown. */
    @Composable
    fun Sync(backStack: SnapshotStateList<StackEntry>, tab: MutableState<MainTab>, tabKeepsDetail: () -> Boolean)
}

internal expect fun platformNavHistory(): NavHistory?
