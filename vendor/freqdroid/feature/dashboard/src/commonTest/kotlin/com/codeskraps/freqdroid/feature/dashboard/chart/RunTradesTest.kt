package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals

class RunTradesTest {
    private fun trade(id: Int, pair: String, profit: Double, ratio: Double = 0.0) =
        closedTrade(BACKTEST_BOT_ID, id, profitAbs = profit).copy(pair = pair, profitRatio = ratio)

    @Test
    fun thePairThatMadeTheMostIsFirst() {
        val pairs = runPairs(listOf(trade(1, "A/USDT", 1.0), trade(2, "B/USDT", 5.0), trade(3, "A/USDT", 2.0), trade(4, "C/USDT", -1.0)))
        assertEquals(listOf(RunPair("B/USDT", 1, 5.0), RunPair("A/USDT", 2, 3.0), RunPair("C/USDT", 1, -1.0)), pairs)
        assertEquals(emptyList(), runPairs(emptyList()))
    }

    @Test
    fun theListsPlacesAreTheRuns() {
        val trades = listOf(trade(1, "A/USDT", 1.0, 0.01), trade(2, "A/USDT", 1.0, -0.02), trade(3, "A/USDT", 1.0, 0.03))
        assertEquals(listOf(2, 1, 0), RunTradesOrder.NEWEST.of(trades))
        assertEquals(listOf(2, 0, 1), RunTradesOrder.BEST.of(trades))
        assertEquals(listOf(1, 0, 2), RunTradesOrder.WORST.of(trades))
        assertEquals(emptyList(), RunTradesOrder.NEWEST.of(emptyList()))
    }
}
