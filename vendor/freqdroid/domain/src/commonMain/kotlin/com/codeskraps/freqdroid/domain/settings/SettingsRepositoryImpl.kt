package com.codeskraps.freqdroid.domain.settings

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.GROUP_ALL_BOTS_KEY
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// These names are what's stored on users' devices: never rename one.
private const val KEY_NTFY_URL = "ntfy_server_url"
private const val KEY_NTFY_ENABLED = "ntfy_enabled"
private const val KEY_NTFY_USERNAME = "ntfy_username"
// A secret: stored via getSecret/putSecret, never in the settings table.
private const val KEY_NTFY_PASSWORD = "ntfy_password"
private const val KEY_NTFY_DELIVERY_MODE = "ntfy_delivery_mode"
private const val KEY_NTFY_POLL_INTERVAL = "ntfy_poll_interval_minutes"

/**
 * [SettingsRepository] over the settings table. [defaultDeliveryMode] is the platform's (Android
 * runs a foreground service, iPhone polls); [shareGroupAllBots] mirrors that setting where the
 * iPhone's Notification Service Extension can read it, and runs at start too, so the extension
 * agrees with the app after a restore.
 */
class SettingsRepositoryImpl(
    private val settings: SettingsLocalDataSource,
    private val defaultDeliveryMode: NtfyDeliveryMode,
    private val shareGroupAllBots: (Boolean) -> Unit = {},
) : SettingsRepository {

    private val _ntfyEnabled = MutableStateFlow(settings.getString(KEY_NTFY_ENABLED, "false") == "true")
    override val ntfyEnabled: StateFlow<Boolean> = _ntfyEnabled.asStateFlow()

    override fun setNtfyEnabled(enabled: Boolean) {
        settings.putString(KEY_NTFY_ENABLED, enabled.toString())
        _ntfyEnabled.value = enabled
    }

    private val _ntfyUrl = MutableStateFlow(settings.getString(KEY_NTFY_URL, ""))
    override val ntfyUrl: StateFlow<String> = _ntfyUrl.asStateFlow()

    override fun setNtfyUrl(url: String) {
        settings.putString(KEY_NTFY_URL, url)
        _ntfyUrl.value = url
    }

    private val _ntfyUsername = MutableStateFlow(settings.getString(KEY_NTFY_USERNAME, ""))
    override val ntfyUsername: StateFlow<String> = _ntfyUsername.asStateFlow()

    override fun setNtfyUsername(value: String) {
        settings.putString(KEY_NTFY_USERNAME, value)
        _ntfyUsername.value = value
    }

    // Empty when unreadable (e.g. its key didn't survive a restore): ntfy then rejects the
    // login and the user enters the password again.
    private val _ntfyPassword = MutableStateFlow(settings.getSecret(KEY_NTFY_PASSWORD).orEmpty())
    override val ntfyPassword: StateFlow<String> = _ntfyPassword.asStateFlow()

    override fun setNtfyPassword(value: String) {
        settings.putSecret(KEY_NTFY_PASSWORD, value)
        _ntfyPassword.value = value
    }

    private val _ntfyDeliveryMode = MutableStateFlow(
        NtfyDeliveryMode.entries.firstOrNull { it.name == settings.getString(KEY_NTFY_DELIVERY_MODE, "") }
            ?: defaultDeliveryMode
    )
    override val ntfyDeliveryMode: StateFlow<NtfyDeliveryMode> = _ntfyDeliveryMode.asStateFlow()

    override fun setNtfyDeliveryMode(mode: NtfyDeliveryMode) {
        settings.putString(KEY_NTFY_DELIVERY_MODE, mode.name)
        _ntfyDeliveryMode.value = mode
    }

    private val _ntfyPollIntervalMinutes =
        MutableStateFlow(settings.getString(KEY_NTFY_POLL_INTERVAL, "").toIntOrNull() ?: 60)
    override val ntfyPollIntervalMinutes: StateFlow<Int> = _ntfyPollIntervalMinutes.asStateFlow()

    override fun setNtfyPollIntervalMinutes(minutes: Int) {
        settings.putString(KEY_NTFY_POLL_INTERVAL, minutes.toString())
        _ntfyPollIntervalMinutes.value = minutes
    }

    private val _groupAllBots =
        MutableStateFlow((settings.getString(GROUP_ALL_BOTS_KEY, "false") == "true").also(shareGroupAllBots))
    override val groupAllBots: StateFlow<Boolean> = _groupAllBots.asStateFlow()

    override fun setGroupAllBots(enabled: Boolean) {
        settings.putString(GROUP_ALL_BOTS_KEY, enabled.toString())
        shareGroupAllBots(enabled)
        _groupAllBots.value = enabled
    }

    private val strings = mutableMapOf<String, MutableStateFlow<String>>()

    override fun string(key: String, default: String): StateFlow<String> =
        flowFor(key, default).asStateFlow()

    override fun putString(key: String, value: String) {
        settings.putString(key, value)
        flowFor(key, value).value = value
    }

    // The settings are read and written from the main thread, as ThemeState's were.
    private fun flowFor(key: String, default: String): MutableStateFlow<String> =
        strings.getOrPut(key) { MutableStateFlow(settings.getString(key, default)) }
}
