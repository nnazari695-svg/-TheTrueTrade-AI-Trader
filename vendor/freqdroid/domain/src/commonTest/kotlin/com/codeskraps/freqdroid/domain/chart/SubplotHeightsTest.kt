package com.codeskraps.freqdroid.domain.chart

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubplotHeightsTest {

    private companion object {
        const val BOT = 7L
    }

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private fun config(vararg subplots: String) =
        PlotConfig(id = 1, name = "test", subplots = subplots.associateWith { emptyMap() })

    @Test
    fun encodeDecodeRoundTripsNamesWithEquals() {
        val heights = mapOf("RSI" to 0.2f, "a=b" to 0.125f)
        assertEquals(heights, decodeSubplotHeights(encodeSubplotHeights(heights)))
    }

    @Test
    fun decodeSkipsMalformedLines() {
        assertEquals(mapOf("RSI" to 0.2f), decodeSubplotHeights("0.2=RSI\nnope\n=x\nabc=MACD"))
        assertTrue(decodeSubplotHeights("").isEmpty())
    }

    @Test
    fun savedHeightsComeBackForTheSameSubplots() {
        val settings = MapSettings()
        val heights = mapOf("RSI" to 0.2f, "MACD" to 0.3f)
        settings.saveSubplotHeights(BOT, heights)
        assertEquals(heights, settings.subplotHeightsFor(BOT, config("MACD", "RSI")))
    }

    @Test
    fun savedHeightsResetWhenSubplotsChange() {
        val settings = MapSettings()
        settings.saveSubplotHeights(BOT, mapOf("RSI" to 0.2f, "MACD" to 0.3f))

        // A subplot added: back to the defaults, and the saved set is gone.
        assertTrue(settings.subplotHeightsFor(BOT, config("RSI", "MACD", "ATR")).isEmpty())
        assertTrue(settings.subplotHeightsFor(BOT, config("RSI", "MACD")).isEmpty())
    }

    @Test
    fun savedHeightsResetWhenNoPlotConfig() {
        val settings = MapSettings()
        settings.saveSubplotHeights(BOT, mapOf("RSI" to 0.2f))
        assertTrue(settings.subplotHeightsFor(BOT, null).isEmpty())
        assertTrue(settings.subplotHeightsFor(BOT, config("RSI")).isEmpty())
    }

    @Test
    fun eachBotKeepsItsOwnHeights() {
        val settings = MapSettings()
        settings.saveSubplotHeights(1L, mapOf("RSI" to 0.2f))
        settings.saveSubplotHeights(2L, mapOf("RSI" to 0.4f))
        assertEquals(mapOf("RSI" to 0.2f), settings.subplotHeightsFor(1L, config("RSI")))
        assertEquals(mapOf("RSI" to 0.4f), settings.subplotHeightsFor(2L, config("RSI")))
    }

    @Test
    fun theAppWideKeyIsDropped() {
        val settings = MapSettings()
        settings.values["chart_subplot_heights"] = "0.2=RSI"
        assertTrue(settings.subplotHeightsFor(1L, config("RSI")).isEmpty())
        assertEquals("", settings.values["chart_subplot_heights"])
    }
}
