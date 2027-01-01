package com.codeskraps.freqdroid.domain.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the app is in front. [SyncEngine] syncs and the bots' websockets stay open only then. */
interface AppLifecycle {
    val isForeground: StateFlow<Boolean>
}

/** Fed by the platform: Android's process lifecycle, iOS's scene phase. Starts in the background. */
class MutableAppLifecycle(initial: Boolean = false) : AppLifecycle {
    private val state = MutableStateFlow(initial)
    override val isForeground: StateFlow<Boolean> = state.asStateFlow()

    fun setForeground(foreground: Boolean) {
        state.value = foreground
    }
}
