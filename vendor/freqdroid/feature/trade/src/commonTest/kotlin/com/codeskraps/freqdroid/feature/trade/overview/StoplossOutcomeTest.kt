package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoplossOutcomeTest {

    private fun open(
        id: Int,
        amount: Double = 1.0,
        openRate: Double = 100.0,
        currentRate: Double? = 110.0,
        distRatio: Double? = -0.1,
        profitAbs: Double = 10.0,
        isShort: Boolean = false,
    ) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = openRate * amount, amount = amount,
        openDate = "2026-12-01 10:00:00", closeDate = null, openRate = openRate, closeRate = null,
        profitAbs = profitAbs, profitRatio = profitAbs / (openRate * amount), isOpen = true,
        leverage = null, isShort = isShort, enterTag = null, exitReason = null,
        currentRate = currentRate, stoplossCurrentDistRatio = distRatio,
    )

    @Test
    fun longLosesTheDropToItsStop() {
        // Entry 100, now 110 (+10), stop 5% below now at 104.5: 4.5 above the entry.
        assertEquals(4.5, stoplossOutcome(listOf(open(1, distRatio = -0.05)))!!, 1e-9)
    }

    @Test
    fun longBelowItsEntryLoses() {
        // Entry 100, now 95 (-5), stop at 90: -10.
        val t = open(1, currentRate = 95.0, profitAbs = -5.0, distRatio = 90.0 / 95.0 - 1.0)
        assertEquals(-10.0, stoplossOutcome(listOf(t))!!, 1e-9)
    }

    @Test
    fun shortsStopIsAbove() {
        // Short at 100, now 98 (+2 × 2), stop at 105: -10.
        val t = open(1, amount = 2.0, currentRate = 98.0, profitAbs = 4.0, distRatio = 105.0 / 98.0 - 1.0, isShort = true)
        assertEquals(-10.0, stoplossOutcome(listOf(t))!!, 1e-9)
    }

    @Test
    fun feesInTheCurrentProfitCarryOver() {
        // As longLosesTheDropToItsStop, with 0.3 of fees already in the profit.
        assertEquals(4.2, stoplossOutcome(listOf(open(1, profitAbs = 9.7, distRatio = -0.05)))!!, 1e-9)
    }

    @Test
    fun sumsTradesAndSkipsOnesWithoutData() {
        val trades = listOf(
            open(1, distRatio = -0.05), // +4.5
            open(2, currentRate = 95.0, profitAbs = -5.0, distRatio = 90.0 / 95.0 - 1.0), // -10
            open(3, distRatio = null),
            open(4, currentRate = null),
            open(5, amount = 0.0, profitAbs = 0.0), // entry not filled yet
        )
        assertEquals(-5.5, stoplossOutcome(trades)!!, 1e-9)
    }

    @Test
    fun nullWithNothingToCount() {
        assertNull(stoplossOutcome(emptyList()))
        assertNull(stoplossOutcome(listOf(open(1, distRatio = null))))
    }
}
