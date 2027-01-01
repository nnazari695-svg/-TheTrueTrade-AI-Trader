package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClosedTradeRunsTest {

    private fun closed(botId: Long, close: String, profit: Double, short: Boolean = false, fee: Double = 0.5) = Trade(
        botId = botId, tradeId = 1, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = close, closeDate = close, openRate = 100.0, closeRate = 100.0,
        profitAbs = profit, profitRatio = profit / 100.0, isOpen = false, leverage = null,
        isShort = short, enterTag = null, exitReason = null,
        feeOpenCost = fee, feeOpenCurrency = "USDT", feeCloseCost = fee, feeCloseCurrency = "USDT",
    )

    private val trades = mapOf(
        1L to listOf(closed(1, "2026-12-01 10:00:00", 2.0), closed(1, "2026-12-03 10:00:00", -1.0, short = true)),
        2L to listOf(closed(2, "2026-12-02 10:00:00", 3.0)),
    )

    @Test
    fun botsMergeInCloseOrder() {
        // W (bot 1), W (bot 2), L (bot 1, short).
        val runs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "USDT"), TradeDirection.ALL)
        assertEquals(-1, runs.streaks!!.current)
        assertEquals(2, runs.streaks.longestWin)
        // Fees 3 x 1.0 = 3 on 4 profit after them: 3 / 7.
        assertEquals(3.0 / 7.0 * 100, runs.feeShareOfGross!!, 1e-9)
    }

    @Test
    fun directionFilter() {
        val longs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "USDT"), TradeDirection.LONG)
        assertEquals(2, longs.streaks!!.current)
        val shorts = closedTradeRuns(trades, listOf(1L to "USDT"), TradeDirection.SHORT)
        assertEquals(-1, shorts.streaks!!.current)
        // Lost before fees too: no share.
        assertNull(shorts.feeShareOfGross)
    }

    @Test
    fun mixedStakeCurrenciesHaveNoShare() {
        val runs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "BTC"), TradeDirection.ALL)
        assertNull(runs.feeShareOfGross)
        assertEquals(-1, runs.streaks!!.current)
    }

    @Test
    fun grossProfitAndLoss() {
        val runs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "USDT"), TradeDirection.ALL)
        val g = runs.gross.single()
        assertEquals(GrossTotal("USDT", profit = 5.0, loss = 1.0, wins = 2, losses = 1, avgWinPct = g.avgWinPct, avgLossPct = g.avgLossPct), g)
        assertEquals(2.5, g.avgWinPct!!, 1e-9)
        assertEquals(-1.0, g.avgLossPct!!, 1e-9)
        assertEquals(5.0 / 6.0, g.profitShare!!, 1e-9)
        assertEquals(2.5, g.avgWin!!, 1e-9)
        assertEquals(1.0, g.avgLoss!!, 1e-9)
        val longs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "USDT"), TradeDirection.LONG).gross.single()
        assertNull(longs.avgLoss)
        assertEquals(1.0, longs.profitShare!!, 1e-9)
    }

    @Test
    fun grossPerStakeCurrency() {
        val runs = closedTradeRuns(trades, listOf(1L to "USDT", 2L to "BTC"), TradeDirection.ALL)
        assertEquals(
            listOf(GrossTotal("USDT", 2.0, 1.0, 1, 1, 2.0, -1.0), GrossTotal("BTC", 3.0, 0.0, 1, 0, 3.0, null)),
            runs.gross
        )
    }

    @Test
    fun noTrades() {
        assertEquals(ClosedTradeRuns(), closedTradeRuns(emptyMap(), listOf(1L to "USDT"), TradeDirection.ALL))
    }
}
