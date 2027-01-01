package com.codeskraps.freqdroid.domain.settings

import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's settings as typed [StateFlow]s, over [com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource].
 * The notification settings are typed here because `:core:notifications` reads them; the UI's own
 * preferences (theme, colour, chart) are plain strings under their keys, typed by `UiPrefs` in
 * `:feature:common`. Values are read when it is created, so a coordinator that starts with
 * the app sees the stored value at once, never a default.
 */
interface SettingsRepository : NtfySettings {
    fun setNtfyEnabled(enabled: Boolean)
    fun setNtfyUrl(url: String)
    fun setNtfyUsername(value: String)
    /** Kept in the secure store, never in the settings table. */
    fun setNtfyPassword(value: String)
    fun setNtfyDeliveryMode(mode: NtfyDeliveryMode)
    fun setNtfyPollIntervalMinutes(minutes: Int)
    fun setGroupAllBots(enabled: Boolean)

    /** The stored text under [key], or [default]; one flow per key. */
    fun string(key: String, default: String): StateFlow<String>
    fun putString(key: String, value: String)
}
