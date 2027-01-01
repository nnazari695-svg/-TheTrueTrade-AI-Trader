package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RowStatsTest {

    private fun closed(
        id: Int, pair: String, profit: Double, open: String, close: String?,
        tag: String? = null, exit: String? = null, short: Boolean = false, stake: Double = 100.0
    ) = Trade(
        botId = 1, tradeId = id, pair = pair, stakeAmount = stake, amount = 1.0,
        openDate = open, closeDate = close, openRate = 1.0, closeRate = 1.0,
        profitAbs = profit, profitRatio = profit / stake, isOpen = false, leverage = null,
        isShort = short, enterTag = tag, exitReason = exit,
    )

    private val h = 3_600_000L

    private val trades = listOf(
        closed(1, "BTC/USDT", 1.0, "2026-12-07 00:00:00", "2026-12-07 02:00:00", tag = "ema", exit = "roi"),
        closed(2, "BTC/USDT", -2.0, "2026-12-07 00:00:00", "2026-12-07 04:00:00", exit = "stop_loss", short = true),
        closed(3, "BTC/USDT", 0.0, "2026-12-07 00:00:00", "2026-12-07 06:00:00", tag = "ema", exit = "roi"),
        closed(4, "ETH/USDT", -1.0, "2026-12-07 00:00:00", "2026-12-07 01:00:00", tag = ""),
    )

    @Test
    fun aPairsStats() {
        val s = rowStats(trades, PerformanceTab.PERFORMANCE, "BTC/USDT")!!
        assertEquals(3, s.count)
        assertEquals(2, s.wins)
        assertEquals(200.0 / 3, s.winRatePct, 1e-9)
        assertEquals(2 to 1, s.longs to s.shorts)
        assertEquals(-1.0, s.profitAbs, 1e-9)
        assertEquals(1.0 to 2.0, s.grossProfit to s.grossLoss)
        assertEquals(-1.0 / 3, s.avgProfitPct, 1e-9)
        assertEquals(1, s.best.tradeId)
        assertEquals(2, s.worst.tradeId)
        assertEquals(4 * h, s.avgHeldWinMs) // 2h and 6h
        assertEquals(4 * h, s.avgHeldLossMs)
        // Close order: W (02:00), L (04:00), W (06:00).
        assertEquals(1, s.streaks.current)
        assertEquals("2026-12-07 06:00:00", s.lastClose)
    }

    @Test
    fun labelsAsFreqTradeGivesThem() {
        assertEquals(2, rowStats(trades, PerformanceTab.ENTRIES, "ema")!!.count)
        assertEquals(2, rowStats(trades, PerformanceTab.ENTRIES, "Other")!!.count) // none and ""
        assertEquals(1, rowStats(trades, PerformanceTab.EXITS, "Other")!!.count)
        assertEquals(2, rowStats(trades, PerformanceTab.MIX_TAG, "ema roi")!!.count)
        assertEquals(1, rowStats(trades, PerformanceTab.MIX_TAG, "Other stop_loss")!!.count)
    }

    @Test
    fun bestAndWorstGoByAmountNotPercentage() {
        val at = "2026-12-07 00:00:00"
        val s = rowStats(
            listOf(
                closed(1, "BTC/USDT", 10.0, at, at, stake = 500.0),
                closed(2, "BTC/USDT", 1.0, at, at, stake = 20.0),
                closed(3, "BTC/USDT", -10.0, at, at, stake = 500.0),
                closed(4, "BTC/USDT", -1.0, at, at, stake = 20.0),
            ),
            PerformanceTab.PERFORMANCE, "BTC/USDT"
        )!!
        assertEquals(1 to 3, s.best.tradeId to s.worst.tradeId)
    }

    @Test
    fun noCachedTrades() {
        assertNull(rowStats(trades, PerformanceTab.PERFORMANCE, "SOL/USDT"))
    }
}
