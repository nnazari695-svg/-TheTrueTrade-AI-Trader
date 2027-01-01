package com.codeskraps.freqdroid.feature.common.theme

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspacePrefsTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private fun prefs(settings: SettingsLocalDataSource) =
        UiPrefs(SettingsRepositoryImpl(settings, NtfyDeliveryMode.FOREGROUND_SERVICE))

    @Test
    fun draggedSizesAreKeptForTheNextLaunchUntilReset() {
        val settings = MapSettings()
        prefs(settings).apply {
            assertNull(workspaceSummaryWidth.value)
            assertNull(workspaceChartShare.value)
            setWorkspaceSummaryWidth(420.5f)
            setWorkspaceChartShare(0.7f)
            setWorkspaceDetailWidth(500f)
            setListPaneWidth(350f)
        }
        prefs(settings).apply {
            assertEquals(420.5f, workspaceSummaryWidth.value)
            assertEquals(0.7f, workspaceChartShare.value)
            assertEquals(500f, workspaceDetailWidth.value)
            setWorkspaceDetailWidth(null)
            assertEquals(350f, listPaneWidth.value)
            setListPaneWidth(null)
            setWorkspaceSummaryWidth(null)
            setWorkspaceChartShare(null)
        }
        assertNull(prefs(settings).workspaceDetailWidth.value)
        assertNull(prefs(settings).listPaneWidth.value)
        assertNull(prefs(settings).workspaceSummaryWidth.value)
        assertNull(prefs(settings).workspaceChartShare.value)
    }

    @Test
    fun unusableStoredSizesAreIgnored() {
        val settings = MapSettings().apply {
            values["workspace_summary_width"] = "NaN"
            values["workspace_chart_share"] = "3"
        }
        assertNull(prefs(settings).workspaceSummaryWidth.value)
        assertNull(prefs(settings).workspaceChartShare.value)
    }
}
