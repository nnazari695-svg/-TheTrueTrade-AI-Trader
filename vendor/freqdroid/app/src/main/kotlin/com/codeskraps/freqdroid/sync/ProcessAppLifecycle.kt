package com.codeskraps.freqdroid.sync

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Android's [AppLifecycle]: in front from the process's `ON_START` to its `ON_STOP`. Build it on the main thread. */
class ProcessAppLifecycle : AppLifecycle {
    private val state = MutableStateFlow(false)
    override val isForeground: StateFlow<Boolean> = state.asStateFlow()

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                state.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                state.value = false
            }
        })
    }
}
