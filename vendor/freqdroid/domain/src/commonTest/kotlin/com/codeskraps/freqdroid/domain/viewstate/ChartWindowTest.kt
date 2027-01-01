package com.codeskraps.freqdroid.domain.viewstate

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import kotlin.test.Test
import kotlin.test.assertEquals

class ChartWindowTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    @Test
    fun fullWindowStaysFullAsPointsArrive() {
        // Yesterday: three points, the selector over all of them.
        val yesterday = listOf(10L, 20L, 30L)
        val window = ChartWindow.of(yesterday, 0, 2)
        assertEquals(ChartWindow.ALL, window)
        // This morning: five more trades. Still everything, not the newest three.
        val today = yesterday + listOf(40L, 50L, 60L, 70L, 80L)
        assertEquals(0 to 7, window.indicesIn(today))
    }

    @Test
    fun windowOverOnePointSpreadsOverTwo() {
        // Equity with one entry, then a second: both shown, not the left handle at the right end.
        val one = listOf(100L)
        val window = ChartWindow.of(one, 0, 0)
        assertEquals(ChartWindow.ALL, window)
        assertEquals(0 to 1, window.indicesIn(listOf(100L, 200L)))
    }

    @Test
    fun startKeepsItsDateAndEndFollowsTheNewest() {
        val points = listOf(10L, 20L, 30L, 40L)
        val window = ChartWindow.of(points, 2, 3)
        assertEquals(ChartWindow(startMs = 30L, endMs = null), window)
        assertEquals(2 to 5, window.indicesIn(points + listOf(50L, 60L)))
    }

    @Test
    fun anEndBeforeTheNewestStaysPut() {
        val points = listOf(10L, 20L, 30L, 40L, 50L)
        val window = ChartWindow.of(points, 1, 3)
        assertEquals(ChartWindow(startMs = 20L, endMs = 40L), window)
        assertEquals(1 to 3, window.indicesIn(points + 60L))
    }

    @Test
    fun windowKeepsTwoPointsWhenItsStretchHasGone() {
        val window = ChartWindow(startMs = 500L, endMs = 600L)
        // All points before the saved stretch: the last two.
        assertEquals(2 to 3, window.indicesIn(listOf(10L, 20L, 30L, 40L)))
        // All after it: the first two.
        assertEquals(0 to 1, ChartWindow(startMs = 1L, endMs = 5L).indicesIn(listOf(10L, 20L, 30L)))
    }

    @Test
    fun noOrOnePointIsZeroZero() {
        assertEquals(0 to 0, ChartWindow(startMs = 5L).indicesIn(emptyList()))
        assertEquals(0 to 0, ChartWindow(startMs = 5L).indicesIn(listOf(1L)))
    }

    @Test
    fun encodeDecodeRoundTrips() {
        listOf(ChartWindow.ALL, ChartWindow(5L, null), ChartWindow(null, 9L), ChartWindow(5L, 9L)).forEach {
            assertEquals(it, ChartWindow.decode(it.encode()))
        }
        assertEquals(ChartWindow.ALL, ChartWindow.decode(""))
        assertEquals(ChartWindow.ALL, ChartWindow.decode("garbage"))
    }

    @Test
    fun settingsKeepWindowsAndEnums() {
        val settings = MapSettings()
        settings.putChartWindow(ViewStateKeys.statsEquityWindow(3L), ChartWindow(5L, null))
        assertEquals(ChartWindow(5L, null), settings.chartWindow(ViewStateKeys.statsEquityWindow(3L)))
        assertEquals(ChartWindow.ALL, settings.chartWindow(ViewStateKeys.statsEquityWindow(null)))

        settings.putEnum("k", Direction.LEFT)
        assertEquals(Direction.LEFT, settings.getEnum("k", Direction.RIGHT))
        settings.putString("k", "GONE")
        assertEquals(Direction.RIGHT, settings.getEnum("k", Direction.RIGHT))
    }

    @Test
    fun forBotCoversThePerBotKeys() {
        val keys = ViewStateKeys.forBot(4L)
        assertEquals(keys.size, keys.toSet().size)
        listOf(
            ViewStateKeys.botPeriod(4L),
            ViewStateKeys.botChart(4L),
            ViewStateKeys.botTab(4L),
            ViewStateKeys.statsCumulativeWindow(4L),
            ViewStateKeys.statsEquityWindow(4L),
            ViewStateKeys.chartSignals(4L),
            ViewStateKeys.chartAnnotations(4L),
            ViewStateKeys.chartVisibleCandles(4L),
            ViewStateKeys.backtestProfits(4L),
            ViewStateKeys.backtestForm(4L),
            ViewStateKeys.candleForm(4L),
            ViewStateKeys.candleDownload(4L)
        ).forEach { assertEquals(true, it in keys, it) }
    }

    private enum class Direction { LEFT, RIGHT }
}
