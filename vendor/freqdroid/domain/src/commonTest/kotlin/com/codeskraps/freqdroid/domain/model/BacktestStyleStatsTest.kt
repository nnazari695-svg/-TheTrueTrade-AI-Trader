package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BacktestStyleStatsTest {

    private fun trade(id: Int, open: String, close: String, profit: Double, pair: String = "BTC/USDT", stake: Double = 100.0) = Trade(
        botId = 1, tradeId = id, pair = pair, stakeAmount = stake, amount = 1.0,
        openDate = open, closeDate = close, openRate = 100.0, closeRate = 100.0,
        profitAbs = profit, profitRatio = profit / stake, isOpen = false, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    private val trades = listOf(
        trade(1, "2026-03-01 08:00:00", "2026-03-01 10:00:00", 5.0),
        trade(2, "2026-03-01 11:00:00", "2026-03-01 20:30:00", -2.0, pair = "ETH/USDT"),
        // 2 March: nothing closes, a draw day. 3 March: two trades that cancel out, also a draw.
        trade(3, "2026-03-02 09:00:00", "2026-03-03 09:00:00", 1.1, pair = "ETH/USDT"),
        trade(4, "2026-03-03 10:00:00", "2026-03-03 10:00:29", -1.1),
        trade(5, "2026-03-04 00:00:00", "2026-03-04 06:00:31", -4.0, pair = "SOL/USDT"),
        trade(6, "2026-03-04 07:00:00", "2026-03-05 07:00:00", 0.0),
    )

    @Test
    fun daysRunFromTheFirstCloseToTheLastWithEmptyDaysAsDraws() {
        val d = dayStats(trades)!!
        // 1 Mar +3, 2 Mar 0, 3 Mar 0, 4 Mar -4, 5 Mar 0.
        assertEquals(Triple(1, 3, 1), Triple(d.winning, d.draw, d.losing))
        assertEquals(3.0, d.bestAbs, 1e-12)
        assertEquals(-4.0, d.worstAbs, 1e-12)
        assertEquals(0.03, d.bestRatio, 1e-12)
        assertEquals(-0.04, d.worstRatio, 1e-12)
        // -1 over the 5 days, the draws counted.
        assertEquals(-0.2, d.avgAbs, 1e-12)
        assertEquals(-0.002, d.avgRatio, 1e-12)
        // 3 on the 200 staked on 1 Mar, -4 on 4 Mar's 100, and their average over the 5 days.
        assertEquals(0.015, d.bestStakeRatio, 1e-12)
        assertEquals(-0.04, d.worstStakeRatio, 1e-12)
        assertEquals(-0.005, d.avgStakeRatio, 1e-12)
        // Six trades over the 3 whole days from 1 Mar 08:00 to 5 Mar 07:00.
        assertEquals(2.0, d.tradesPerDay, 1e-12)
        assertNull(dayStats(emptyList()))
    }

    @Test
    fun aDaysPercentageIsOfTheDayWithTheAmount() {
        // 2 Mar has the higher percentage, 1 Mar the most money.
        val d = dayStats(
            listOf(
                trade(1, "2026-03-01 08:00:00", "2026-03-01 10:00:00", 10.0, stake = 1000.0),
                trade(2, "2026-03-02 08:00:00", "2026-03-02 10:00:00", 5.0, stake = 50.0),
            )
        )!!
        assertEquals(10.0, d.bestAbs, 1e-12)
        assertEquals(0.01, d.bestStakeRatio, 1e-12)
        assertEquals(5.0, d.worstAbs, 1e-12)
        assertEquals(0.1, d.worstStakeRatio, 1e-12)
    }

    @Test
    fun durationsSplitWinnersAndLosersAndLeaveDrawsOut() {
        val r = durationRange(trades)
        assertEquals(2 * 3_600_000L, r.shortestWin)
        assertEquals(24 * 3_600_000L, r.longestWin)
        // 29 s rounds to 0 minutes; the longest loser is trade 2, 9 h 30 m.
        assertEquals(0L, r.shortestLoss)
        assertEquals(9 * 3_600_000L + 30 * 60_000L, r.longestLoss)
        // 6 h 0 m 31 s rounds to 6 h 1 m.
        assertEquals(6 * 3_600_000L + 60_000L, durationRange(trades.filter { it.tradeId == 5 }).longestLoss)
    }

    @Test
    fun worstPairIsTheLeastProfitInCoinWithTwoPairsOrMore() {
        val w = worstPair(trades)!!
        assertEquals("SOL/USDT", w.pair)
        assertEquals(-4.0, w.profitAbs, 1e-12)
        assertEquals(-0.04, w.profitRatio, 1e-12)
        assertNull(worstPair(trades.filter { it.pair == "BTC/USDT" }))
    }

    @Test
    fun bestAndWorstTradeGoByAmountAndByRatioAcrossCurrencies() {
        // The small trades 7 and 8 have the highest and lowest percentage, 1 and 5 the most and least money.
        val all = trades +
            trade(7, "2026-03-05 08:00:00", "2026-03-05 09:00:00", 3.0, stake = 10.0) +
            trade(8, "2026-03-05 08:00:00", "2026-03-05 09:00:00", -2.0, stake = 10.0)
        fun ids(oneCurrency: Boolean) = bestAndWorstTrade(all, oneCurrency)?.let { (best, worst) -> best.tradeId to worst.tradeId }
        assertEquals(1 to 5, ids(oneCurrency = true))
        assertEquals(7 to 8, ids(oneCurrency = false))
        assertNull(bestAndWorstTrade(emptyList()))
    }
}
