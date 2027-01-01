package com.codeskraps.freqdroid.domain.analytics

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ShareUsageStatsTest {

    private class RecordingUsageStats : UsageStats {
        val enabledCalls = mutableListOf<Boolean>()
        override fun trackPageView(page: String) = Unit
        override fun trackEvent(name: String, data: Map<String, Any?>) = Unit
        override fun setEnabled(enabled: Boolean) {
            enabledCalls += enabled
        }
    }

    private class MapSettings(private val failPut: Boolean = false) : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) {
            if (failPut) error("disk full")
            values[key] = value
        }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    @Test
    fun usageStatsAreOnUntilTheUserTurnsThemOff() {
        val usageStats = RecordingUsageStats()
        val settings = MapSettings()

        ApplyShareUsageStatsUseCase(usageStats, settings)()

        assertEquals(listOf(true), usageStats.enabledCalls)
        assertTrue(GetShareUsageStatsUseCase(settings)())
    }

    @Test
    fun aSavedOptOutIsAppliedAtStartUp() {
        val usageStats = RecordingUsageStats()
        val settings = MapSettings().apply { values[KEY_SHARE_USAGE_STATS] = "false" }

        ApplyShareUsageStatsUseCase(usageStats, settings)()

        assertEquals(listOf(false), usageStats.enabledCalls)
    }

    @Test
    fun theSwitchSavesTheChoiceAndAppliesItAtOnce() {
        val usageStats = RecordingUsageStats()
        val settings = MapSettings()

        SetShareUsageStatsUseCase(usageStats, settings)(false)

        assertEquals("false", settings.values[KEY_SHARE_USAGE_STATS])
        assertEquals(listOf(false), usageStats.enabledCalls)
        assertEquals(false, GetShareUsageStatsUseCase(settings)())
    }

    @Test
    fun aChoiceThatCouldNotBeSavedIsNotApplied() {
        val usageStats = RecordingUsageStats()

        assertFailsWith<IllegalStateException> { SetShareUsageStatsUseCase(usageStats, MapSettings(failPut = true))(false) }

        assertTrue(usageStats.enabledCalls.isEmpty())
    }
}
