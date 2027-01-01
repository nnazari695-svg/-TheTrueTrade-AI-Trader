package com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit

import com.codeskraps.freqdroid.domain.model.EDGE_WINDOW
import com.codeskraps.freqdroid.domain.model.EdgeMetric
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EdgeOfTest {
    // One a day from 1 November: 40 trades, every third a loss.
    private val all = (1..40).map { i ->
        closedTrade(
            1, i,
            profitAbs = if (i % 3 == 0) -1.0 else 2.0,
            closeDate = closeOn(i),
            openDate = closeOn(i)
        )
    }

    private fun closeOn(i: Int): String {
        val month = if (i <= 30) 11 else 12
        val day = if (i <= 30) i else i - 30
        return "2026-$month-${day.toString().padStart(2, '0')} 12:00:00"
    }

    @Test
    fun aPointLooksBackPastThePeriodsStart() {
        // The period keeps the last 5; each still has a full window behind it.
        val shown = all.takeLast(5)
        val edge = edgeOf(all, shown)
        val win = edge.values.getValue(EdgeMetric.WIN_RATE)
        assertEquals(6, win.size)
        assertNull(win[0])
        assertTrue(win.drop(1).all { it != null })
    }

    @Test
    fun theFirstTradesHaveNoneUntilAWindowHasClosed() {
        val win = edgeOf(all, all).values.getValue(EdgeMetric.WIN_RATE)
        assertNull(win[EDGE_WINDOW - 1])
        assertEquals(20.0 / 30.0 * 100.0, win[EDGE_WINDOW]!!, 1e-9)
    }

    @Test
    fun oneCurrencyIsPerTradeInCoin() {
        val edge = edgeOf(all, all)
        assertFalse(edge.inPercent)
        assertEquals("USDT", edge.currency)
    }
}
