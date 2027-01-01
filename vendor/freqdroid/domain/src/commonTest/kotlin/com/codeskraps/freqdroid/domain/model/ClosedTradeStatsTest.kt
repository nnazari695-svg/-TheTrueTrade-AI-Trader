package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClosedTradeStatsTest {

    private fun closed(
        id: Int,
        profitAbs: Double,
        feeOpen: Double? = 0.1,
        feeOpenCurrency: String? = "USDT",
        feeClose: Double? = 0.1,
        feeCloseCurrency: String? = "USDT",
        openRate: Double = 100.0,
        closeRate: Double = 110.0,
    ) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = "2026-12-01 10:00:00", closeDate = "2026-12-01 12:00:00",
        openRate = openRate, closeRate = closeRate, profitAbs = profitAbs, profitRatio = profitAbs / 100.0,
        isOpen = false, leverage = null, isShort = false, enterTag = null, exitReason = null,
        feeOpenCost = feeOpen, feeOpenCurrency = feeOpenCurrency,
        feeCloseCost = feeClose, feeCloseCurrency = feeCloseCurrency,
    )

    @Test
    fun stakeCurrencyFeesAddUpAndGoBackIntoTheProfit() {
        val f = closedTradeFees(listOf(closed(1, 1.8), closed(2, -0.7)), "USDT")!!
        assertEquals(0.4, f.fees, 1e-9)
        assertEquals(1.5, f.beforeFees, 1e-9)
    }

    @Test
    fun baseCoinFeesConvertAtTheTradesRates() {
        // 0.001 BTC at the open rate 100 and 0.002 BTC at the close rate 110.
        val t = closed(1, 1.0, feeOpen = 0.001, feeOpenCurrency = "BTC", feeClose = 0.002, feeCloseCurrency = "BTC")
        assertEquals(0.1 + 0.22, closedTradeFees(listOf(t), "USDT")!!.fees, 1e-9)
    }

    @Test
    fun aFeeInAnotherCurrencyHidesTheTotal() {
        val t = closed(2, 1.0, feeClose = 0.0003, feeCloseCurrency = "BNB")
        assertNull(closedTradeFees(listOf(closed(1, 1.0), t), "USDT"))
    }

    @Test
    fun feesLargerThanTheProfitBeforeThem() {
        // Lost 2 after paying 3 in fees: made 1 before them.
        val trades = (1..15).map { closed(it, -2.0 / 15) }
        val f = closedTradeFees(trades, "USDT")!!
        assertEquals(3.0, f.fees, 1e-9)
        assertEquals(1.0, f.beforeFees, 1e-9)
    }

    @Test
    fun aLossBeforeFees() {
        assertEquals(-4.8, closedTradeFees(listOf(closed(1, -5.0)), "USDT")!!.beforeFees, 1e-9)
    }

    @Test
    fun noFeesReportedOrNoTrades() {
        assertNull(closedTradeFees(listOf(closed(1, 1.0, feeOpen = null, feeClose = null)), "USDT"))
        assertNull(closedTradeFees(emptyList(), "USDT"))
    }

    private fun streaks(vararg profits: Double): Triple<Int, Int, Int> {
        val s = tradeStreaks(profits.mapIndexed { i, p -> closed(i, p) })
        return Triple(s.current, s.longestWin, s.longestLoss)
    }

    @Test
    fun streaksOfMixedTrades() {
        // W W W L L W W W W L L L L L W W: best 4 wins, 5 losses, ends on 2 wins.
        val p = doubleArrayOf(1.0, 1.0, 1.0, -1.0, -1.0, 1.0, 1.0, 1.0, 1.0, -1.0, -1.0, -1.0, -1.0, -1.0, 1.0, 1.0)
        assertEquals(Triple(2, 4, 5), streaks(*p))
    }

    @Test
    fun streakEndingOnLossesIsNegative() {
        assertEquals(Triple(-2, 1, 2), streaks(1.0, -1.0, -1.0))
    }

    @Test
    fun allWinsOrAllLosses() {
        assertEquals(Triple(3, 3, 0), streaks(1.0, 2.0, 3.0))
        assertEquals(Triple(-3, 0, 3), streaks(-1.0, -2.0, -3.0))
    }

    @Test
    fun breakEvenKeepsAWinningStreak() {
        assertEquals(Triple(3, 3, 1), streaks(-1.0, 1.0, 0.0, 1.0))
    }

    @Test
    fun noTradesNoStreak() {
        assertEquals(Triple(0, 0, 0), streaks())
    }

    private fun ranged(id: Int, close: Double, high: Double?, low: Double?, short: Boolean = false) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = "2026-12-01 10:00:00", closeDate = "2026-12-01 12:00:00",
        openRate = 100.0, closeRate = close, profitAbs = 0.0,
        profitRatio = (if (short) 100.0 - close else close - 100.0) / 100.0,
        isOpen = false, leverage = null, isShort = short, enterTag = null, exitReason = null,
        maxRate = high, minRate = low,
    )

    @Test
    fun exitEfficiencyOfLongs() {
        val e = exitEfficiency(
            listOf(
                ranged(1, close = 104.0, high = 108.0, low = 98.0),  // kept 4 of 8, dipped 2%
                ranged(2, close = 102.0, high = 102.0, low = 99.0),  // kept all, dipped 1%
                ranged(3, close = 97.0, high = 103.0, low = 96.0),   // a loser that ran 3% first
            )
        )!!
        assertEquals(75.0, e.winnersKeptPct!!, 1e-9)
        assertEquals(-1.5, e.winnersDipPct!!, 1e-9)
        assertEquals(3.0, e.losersRanPct!!, 1e-9)
        assertEquals(3, e.trades)
    }

    @Test
    fun shortsAreMirrored() {
        // Best price is the low: 100 → 90, closed at 95, after rising to 101 first.
        val e = exitEfficiency(listOf(ranged(1, close = 95.0, high = 101.0, low = 90.0, short = true)))!!
        assertEquals(50.0, e.winnersKeptPct!!, 1e-9)
        assertEquals(-1.0, e.winnersDipPct!!, 1e-9)
        assertNull(e.losersRanPct)
    }

    @Test
    fun rangeWidensToTheCloseAndTradesWithoutOneAreLeftOut() {
        // FreqTrade's max_rate can miss the exit tick: the close counts as the best price.
        val e = exitEfficiency(
            listOf(ranged(1, close = 105.0, high = 104.0, low = 100.0), ranged(2, close = 110.0, high = null, low = null))
        )!!
        assertEquals(100.0, e.winnersKeptPct!!, 1e-9)
        assertEquals(1, e.trades)
        assertNull(exitEfficiency(listOf(ranged(1, close = 110.0, high = null, low = 99.0))))
    }
}
