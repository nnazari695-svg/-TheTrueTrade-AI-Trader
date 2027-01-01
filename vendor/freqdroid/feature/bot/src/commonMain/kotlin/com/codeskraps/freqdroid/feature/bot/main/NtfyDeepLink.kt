package com.codeskraps.freqdroid.feature.bot.main

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Classifies an intent coming from a tapped ntfy notification. */
sealed class NtfyDeepLink {
    /** Open the notifications screen. */
    data object Notifications : NtfyDeepLink()
}

/**
 * App-lifetime store that bridges the Android [MainActivity] intent (platform
 * layer) into the Compose navigation layer. Registered as a Koin singleton.
 *
 * Pattern: producer posts via [post], consumer reads [pending] and calls
 * [consume] after handling so the link is not replayed on recomposition.
 */
class NtfyDeepLinkStore {
    private val _pending = MutableStateFlow<NtfyDeepLink?>(null)
    val pending: StateFlow<NtfyDeepLink?> = _pending.asStateFlow()

    fun post(link: NtfyDeepLink) { _pending.value = link }
    fun consume() { _pending.value = null }
}
