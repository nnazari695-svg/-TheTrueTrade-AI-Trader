package com.codeskraps.freqdroid.feature.dashboard.profitdistribution

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfitBinsTest {

    @Test
    fun noTrades() = assertEquals(emptyList(), binProfits(emptyList(), 10))

    @Test
    fun zeroIsAnEdge() {
        val bins = binProfits(listOf(-0.95, -0.4, 0.3, 0.7, 1.2, 1.9), 10)
        assertTrue(bins.any { it.start == 0.0 }, "a bar starts on 0: $bins")
        bins.forEach { assertTrue(it.end <= 0.0 || it.start >= 0.0, "a bar straddles 0: $it") }
    }

    @Test
    fun niceWidth() {
        // Range 2.85 over 10 bars: 0.285 rounds to 0.25.
        val bins = binProfits(listOf(-0.95, 1.9), 10)
        assertEquals(-1.0, bins.first().start)
        assertEquals(0.25, bins.first().end - bins.first().start, 1e-9)
        assertEquals(2.0, bins.last().end)
    }

    @Test
    fun everyTradeCounted() {
        val values = listOf(-2.3, -0.7, -0.05, 0.1, 0.2, 0.5, 1.0, 1.0, 1.5, 3.1)
        assertEquals(values.size, binProfits(values, 50).sumOf { it.count })
    }

    @Test
    fun theMaximumGoesInTheLastBar() {
        val bins = binProfits(listOf(0.0, 1.0, 2.0), 2)
        // 0..1 holds 0; 1..2 holds 1 and, closed on its upper edge, 2.
        assertEquals(2.0, bins.last().end)
        assertEquals(2, bins.last().count)
    }

    @Test
    fun outliersFoldIntoFadedEdgeBars() {
        val values = List(200) { it / 100.0 } + 50.0
        val bins = binProfits(values, 10)
        assertTrue(bins.last().clipped)
        assertTrue(bins.last().end < 50.0, "the outlier doesn't stretch the axis: ${bins.last()}")
        assertEquals(values.size, bins.sumOf { it.count })
    }

    @Test
    fun oneValue() {
        val bins = binProfits(listOf(1.5), 10)
        assertEquals(1, bins.sumOf { it.count })
    }

    @Test
    fun averages() {
        val values = listOf(-2.0, -1.0, 0.0, 1.0, 3.0)
        assertEquals(2.0, averageWin(values))
        assertEquals(-1.5, averageLoss(values))
        assertNull(averageLoss(listOf(0.5)))
        assertNull(averageWin(listOf(-0.5, 0.0)))
    }
}
