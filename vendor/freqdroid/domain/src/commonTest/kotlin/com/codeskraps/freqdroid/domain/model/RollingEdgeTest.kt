package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RollingEdgeTest {
    private fun trade(id: Int, profit: Double, stake: Double = 100.0) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = stake, amount = 1.0,
        openDate = "2026-12-01 00:00:00", closeDate = "2026-12-01 01:00:00", openRate = 100.0, closeRate = 100.0,
        profitAbs = profit, profitRatio = profit / stake, isOpen = false, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    // Trades 1 to 10's profit, in windows of 4.
    private val trades = listOf(4.0, 4.0, -2.0, 4.0, 4.0, -2.0, -2.0, 2.0, 2.0, -1.0)
        .mapIndexed { i, p -> trade(i + 1, p) }

    @Test
    fun theFirstWindowMinusOneHaveNone() {
        val edge = rollingEdge(trades, EdgeMetric.WIN_RATE, window = 4)
        assertEquals(listOf(null, null, null), edge.take(3))
        assertEquals(trades.size, edge.size)
    }

    @Test
    fun winRateIsTheShareThatWonOverTheLastWindow() {
        val edge = rollingEdge(trades, EdgeMetric.WIN_RATE, window = 4)
        // Trades 1–4: 3 of 4 won; 7–10: 2 of 4.
        assertEquals(75.0, edge[3])
        assertEquals(50.0, edge[9])
    }

    @Test
    fun profitFactorIsGrossProfitOverGrossLoss() {
        val edge = rollingEdge(trades, EdgeMetric.PROFIT_FACTOR, window = 4)
        // Trades 4–7: won 8, lost 4.
        assertEquals(2.0, edge[6]!!, 1e-9)
    }

    @Test
    fun profitFactorHasNoneWithoutALoss() {
        val edge = rollingEdge(listOf(1.0, 2.0, 3.0).mapIndexed { i, p -> trade(i, p) }, EdgeMetric.PROFIT_FACTOR, window = 3)
        assertNull(edge[2])
    }

    @Test
    fun perTradeIsTheAverageProfitInCoinOrInPercent() {
        // Trades 1–4 made 10: 2.5 a trade.
        assertEquals(2.5, rollingEdge(trades, EdgeMetric.PER_TRADE, window = 4)[3]!!, 1e-9)
        // Over stakes of 50, 2.5 a trade is 5 %.
        val halfStakes = trades.map { it.copy(profitRatio = it.profitAbs / 50.0) }
        assertEquals(5.0, rollingEdge(halfStakes, EdgeMetric.PER_TRADE, inPercent = true, window = 4)[3]!!, 1e-9)
    }

    @Test
    fun aBreakEvenEdgeSitsOnItsLine() {
        val even = listOf(1.0, -1.0).mapIndexed { i, p -> trade(i, p) }
        assertEquals(EdgeMetric.WIN_RATE.breakEven, rollingEdge(even, EdgeMetric.WIN_RATE, window = 2)[1])
        assertEquals(EdgeMetric.PROFIT_FACTOR.breakEven, rollingEdge(even, EdgeMetric.PROFIT_FACTOR, window = 2)[1])
        assertEquals(EdgeMetric.PER_TRADE.breakEven, rollingEdge(even, EdgeMetric.PER_TRADE, window = 2)[1])
    }
}
