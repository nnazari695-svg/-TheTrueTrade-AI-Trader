package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IndicatorPlacementTest {

    private val btc = listOf(47_500.0, 47_000.0, 46_500.0).mapIndexed { i, c ->
        Candle(timestamp = i * 300_000L, open = c, high = c + 100, low = c - 100, close = c, volume = 1.0)
    }
    private val coinAt50 = listOf(49.0, 50.0, 51.0).mapIndexed { i, c ->
        Candle(timestamp = i * 300_000L, open = c, high = c + 0.5, low = c - 0.5, close = c, volume = 1.0)
    }

    @Test
    fun bandsAndAveragesGoOnThePriceChart() {
        assertTrue(isOnPriceScale(listOf(listOf(46_944.0, 46_500.0, 45_609.0), listOf(48_025.0, 47_000.0, 46_658.0)), btc))
    }

    @Test
    fun oscillatorsGoInAPanel() {
        assertFalse(isOnPriceScale(listOf(listOf(0.86, 0.87, 0.88)), btc))
        // An RSI on a coin priced near its values still swings too far.
        assertFalse(isOnPriceScale(listOf(listOf(28.0, 35.0, 50.0, 66.0, 74.0)), coinAt50))
    }

    @Test
    fun noValuesOrNoCandlesGoInAPanel() {
        assertFalse(isOnPriceScale(listOf(listOf(null, null)), btc))
        assertFalse(isOnPriceScale(listOf(listOf(47_000.0)), emptyList()))
    }
}
