package com.codeskraps.freqdroid.feature.common.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A menu outside the navigation asking it to go somewhere: the macOS app menu's Settings… (⌘,).
 * Handled by AppNavigation, as [com.codeskraps.freqdroid.feature.common.alerts.AlertLinks] is.
 */
class MenuCommands {
    enum class Command { OpenSettings }

    private val _pending = MutableStateFlow<Command?>(null)
    val pending: StateFlow<Command?> = _pending.asStateFlow()

    fun send(command: Command) { _pending.value = command }
    fun consume() { _pending.value = null }
}
