package com.codeskraps.freqdroid.feature.bot.main

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Classifies an intent coming from a tapped home-screen widget. */
sealed class WidgetDeepLink {
    /** Open the bot comparison (aggregate summary) screen. */
    data object Summary : WidgetDeepLink()

    /** Open the bot comparison screen scoped to the given bot (or summary if bot missing). */
    data class BotComparison(val botId: Long) : WidgetDeepLink()
}

/**
 * App-lifetime store that bridges a widget tap (platform layer) into the
 * Compose navigation layer. Mirrors [NtfyDeepLinkStore]. Registered as a
 * Koin singleton in `botModule`.
 */
class WidgetDeepLinkStore {
    private val _pending = MutableStateFlow<WidgetDeepLink?>(null)
    val pending: StateFlow<WidgetDeepLink?> = _pending.asStateFlow()

    fun post(link: WidgetDeepLink) { _pending.value = link }
    fun consume() { _pending.value = null }
}
