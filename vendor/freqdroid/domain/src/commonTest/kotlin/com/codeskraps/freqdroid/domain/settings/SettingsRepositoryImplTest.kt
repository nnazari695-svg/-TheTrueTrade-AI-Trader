package com.codeskraps.freqdroid.domain.settings

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsRepositoryImplTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        val secrets = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = secrets[key]
        override fun putSecret(key: String, value: String) { secrets[key] = value }
    }

    /** What ThemeState stored before 4.5: these keys and values are on users' devices. */
    @Test
    fun readsWhatThemeStateStored() {
        val settings = MapSettings().apply {
            values += mapOf(
                "ntfy_enabled" to "true",
                "ntfy_server_url" to "https://ntfy.example",
                "ntfy_username" to "me",
                "ntfy_delivery_mode" to "FCM_RELAY",
                "ntfy_poll_interval_minutes" to "30",
                "notifications_group_all_bots" to "true",
            )
            secrets["ntfy_password"] = "secret"
        }
        val repo = SettingsRepositoryImpl(settings, NtfyDeliveryMode.FOREGROUND_SERVICE)

        assertTrue(repo.ntfyEnabled.value)
        assertEquals("https://ntfy.example", repo.ntfyUrl.value)
        assertEquals("me", repo.ntfyUsername.value)
        assertEquals("secret", repo.ntfyPassword.value)
        assertEquals(NtfyDeliveryMode.FCM_RELAY, repo.ntfyDeliveryMode.value)
        assertEquals(30, repo.ntfyPollIntervalMinutes.value)
        assertTrue(repo.groupAllBots.value)
    }

    @Test
    fun nothingStoredGivesThePlatformDefaults() {
        val repo = SettingsRepositoryImpl(MapSettings(), NtfyDeliveryMode.WORK_MANAGER)

        assertFalse(repo.ntfyEnabled.value)
        assertEquals("", repo.ntfyPassword.value)
        assertEquals(NtfyDeliveryMode.WORK_MANAGER, repo.ntfyDeliveryMode.value)
        assertEquals(60, repo.ntfyPollIntervalMinutes.value)
    }

    @Test
    fun theSettersStoreUnderTheSameKeysAndThePasswordStaysSecret() {
        val settings = MapSettings()
        val repo = SettingsRepositoryImpl(settings, NtfyDeliveryMode.FOREGROUND_SERVICE)

        repo.setNtfyEnabled(true)
        repo.setNtfyPassword("pw")
        repo.setNtfyDeliveryMode(NtfyDeliveryMode.WORK_MANAGER)

        assertEquals("true", settings.values["ntfy_enabled"])
        assertEquals("WORK_MANAGER", settings.values["ntfy_delivery_mode"])
        assertEquals("pw", settings.secrets["ntfy_password"])
        assertFalse("ntfy_password" in settings.values)
        assertTrue(repo.ntfyEnabled.value)
    }

    @Test
    fun groupAllBotsIsMirroredAtStartAndOnChange() {
        val mirrored = mutableListOf<Boolean>()
        val settings = MapSettings().apply { values["notifications_group_all_bots"] = "true" }
        val repo = SettingsRepositoryImpl(settings, NtfyDeliveryMode.WORK_MANAGER) { mirrored += it }

        repo.setGroupAllBots(false)

        assertEquals(listOf(true, false), mirrored)
    }

    @Test
    fun stringsAreOneFlowPerKeyAndFollowPuts() {
        val settings = MapSettings().apply { values["theme_mode"] = "DARK" }
        val repo = SettingsRepositoryImpl(settings, NtfyDeliveryMode.WORK_MANAGER)
        val flow = repo.string("theme_mode", "")

        repo.putString("theme_mode", "LIGHT")

        assertEquals("LIGHT", flow.value)
        assertEquals("LIGHT", repo.string("theme_mode", "").value)
        assertEquals("LIGHT", settings.values["theme_mode"])
    }
}
