package com.codeskraps.freqdroid.domain.alerts

import com.codeskraps.freqdroid.domain.model.AlertGroup
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings → Alerts (desktop and web), kept as strings under their keys in [SettingsRepository]:
 * on or off, which [AlertGroup]s, muted bots, a pause, and the web's browser notifications.
 */
class AlertPrefs(private val settings: SettingsRepository) {

    private val _enabled = MutableStateFlow(settings.string(KEY_ENABLED, "true").value == "true")
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(on: Boolean) {
        settings.putString(KEY_ENABLED, on.toString())
        _enabled.value = on
    }

    private val _groups = MutableStateFlow(decodeGroups(settings.string(KEY_GROUPS, "").value))
    val groups: StateFlow<Set<AlertGroup>> = _groups.asStateFlow()

    fun setGroup(group: AlertGroup, on: Boolean) {
        val next = if (on) _groups.value + group else _groups.value - group
        settings.putString(KEY_GROUPS, encodeGroups(next))
        _groups.value = next
    }

    private val _mutedBots = MutableStateFlow(decodeIds(settings.string(KEY_MUTED, "").value))
    val mutedBots: StateFlow<Set<Long>> = _mutedBots.asStateFlow()

    fun setMuted(botId: Long, muted: Boolean) {
        val next = if (muted) _mutedBots.value + botId else _mutedBots.value - botId
        settings.putString(KEY_MUTED, next.joinToString(","))
        _mutedBots.value = next
    }

    /** Epoch ms until which nothing pops up; 0 when not paused. */
    private val _pausedUntil = MutableStateFlow(settings.string(KEY_PAUSED_UNTIL, "0").value.toLongOrNull() ?: 0L)
    val pausedUntil: StateFlow<Long> = _pausedUntil.asStateFlow()

    fun pauseUntil(epochMs: Long) {
        settings.putString(KEY_PAUSED_UNTIL, epochMs.toString())
        _pausedUntil.value = epochMs
    }

    fun resume() = pauseUntil(0)

    /** The web: alerts also as the browser's notifications while the tab is hidden. */
    private val _browserNotifications = MutableStateFlow(settings.string(KEY_BROWSER, "false").value == "true")
    val browserNotifications: StateFlow<Boolean> = _browserNotifications.asStateFlow()

    fun setBrowserNotifications(on: Boolean) {
        settings.putString(KEY_BROWSER, on.toString())
        _browserNotifications.value = on
    }

    companion object {
        const val KEY_ENABLED = "alerts_enabled"
        const val KEY_GROUPS = "alerts_groups"
        const val KEY_MUTED = "alerts_muted_bots"
        const val KEY_PAUSED_UNTIL = "alerts_paused_until"
        const val KEY_BROWSER = "alerts_browser_notifications"

        /** Stored as "EXITS:1,ENTRIES:0": a group not stored yet takes its default. */
        internal fun decodeGroups(stored: String): Set<AlertGroup> {
            val saved = stored.split(',').mapNotNull { part ->
                val (name, on) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                AlertGroup.entries.firstOrNull { it.name == name }?.let { it to (on == "1") }
            }.toMap()
            return AlertGroup.entries.filter { saved[it] ?: it.onByDefault }.toSet()
        }

        internal fun encodeGroups(on: Set<AlertGroup>): String =
            AlertGroup.entries.joinToString(",") { "${it.name}:${if (it in on) 1 else 0}" }

        internal fun decodeIds(stored: String): Set<Long> =
            stored.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
    }
}
