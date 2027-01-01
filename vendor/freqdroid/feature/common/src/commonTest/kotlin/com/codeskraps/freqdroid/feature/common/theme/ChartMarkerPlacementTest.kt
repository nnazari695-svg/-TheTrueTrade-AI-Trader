package com.codeskraps.freqdroid.feature.common.theme

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import kotlin.test.Test
import kotlin.test.assertEquals

class ChartMarkerPlacementTest {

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
    fun defaultsToFillPrice() {
        assertEquals(ChartMarkerPlacement.FILL_PRICE, prefs(MapSettings()).chartMarkerPlacement.value)
    }

    @Test
    fun choiceIsKeptForTheNextLaunch() {
        val settings = MapSettings()
        prefs(settings).setChartMarkerPlacement(ChartMarkerPlacement.OFF)
        assertEquals(ChartMarkerPlacement.OFF, prefs(settings).chartMarkerPlacement.value)
    }

    @Test
    fun unknownStoredValueFallsBackToDefault() {
        val settings = MapSettings().apply { values["chart_marker_placement"] = "BOTH" }
        assertEquals(ChartMarkerPlacement.DEFAULT, prefs(settings).chartMarkerPlacement.value)
    }
}
