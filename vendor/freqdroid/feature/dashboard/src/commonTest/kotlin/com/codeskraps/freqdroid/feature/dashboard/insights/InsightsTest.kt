package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.excursion
import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class InsightsTest {

    @Test
    fun aDayIsTheUtcDayItsTradesClosed() {
        val byDay = tradesByDay(
            listOf(
                closedTrade(1, 1, profitAbs = 5.0, closeDate = "2026-10-02 00:00:00"),
                closedTrade(1, 2, profitAbs = -2.0, closeDate = "2026-10-02 23:59:59"),
                closedTrade(1, 3, profitAbs = -8.0, closeDate = "2026-10-31 10:00:00"),
                closedTrade(1, 4, profitAbs = 9.0, closeDate = "2026-11-01 10:00:00"),
            )
        )
        val month = calendarMonth(byDay, YearMonth(2026, 10))
        assertEquals(31, month.days.size)
        assertEquals(3, month.leadingBlanks) // 1 October 2026 is a Thursday
        assertEquals(listOf(2, 1), month.days[1].trades.map { it.tradeId })
        assertEquals(3.0, month.days[1].profit)
        assertEquals(1.5, month.days[1].profitPct, 1e-9) // 3 on 200 staked
        assertEquals(0.0, month.days[0].profitPct)
        assertEquals(-5.0, month.profit)
        assertEquals(3, month.tradeCount)
        assertEquals(1 to 1, month.greenDays to month.redDays)
        assertEquals(1f, month.strength(month.days[30]))
        assertEquals(0.375f, month.strength(month.days[1]))
        assertEquals(0f, month.strength(month.days[0]))
    }

    @Test
    fun monthsStepOverTheYear() {
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).next)
        assertEquals(YearMonth(2025, 12), YearMonth(2026, 1).previous)
        assertTrue(YearMonth(2025, 12) < YearMonth(2026, 1))
        assertEquals(YearMonth(2026, 2), DateParts(2026, 2, 3).yearMonth)
    }

    @Test
    fun whatIfNeedsEnoughTrades() {
        assertNull(whatIf(List(WHAT_IF_MIN_TRADES - 1) { 1.0 }))
        assertNotNull(whatIf(List(WHAT_IF_MIN_TRADES) { 1.0 }))
    }

    @Test
    fun whatIfAddsUpDrawnTrades() {
        val same = assertNotNull(whatIf(List(30) { 2.0 }, next = 10))
        assertEquals(11, same.steps.size)
        assertEquals(WhatIfStep(0.0, 0.0, 0.0, 0.0, 0.0), same.steps.first())
        assertEquals(WhatIfStep(20.0, 20.0, 20.0, 20.0, 20.0), same.steps.last())
        assertEquals(100.0, same.endInProfitPct)
        assertEquals(0.0, same.typicalDrawdown)

        val mixed = List(60) { if (it % 2 == 0) 3.0 else -2.0 }
        val w = assertNotNull(whatIf(mixed))
        assertEquals(w, whatIf(mixed))
        with(w.steps.last()) { assertTrue(p5 < p25 && p25 < p50 && p50 < p75 && p75 < p95) }
        // 100 trades of 0.5 on average.
        assertEquals(50.0, w.steps.last().p50, 10.0)
        assertTrue(w.endInProfitPct in 90.0..100.0)
        assertTrue(w.typicalDrawdown > 0.0)
    }

    @Test
    fun nineInTenWinnersStayedWithinTheirNinthSmallestDip() {
        // Winners that dipped 1 to 10% and closed 5% up; a loser that fell much further.
        val winners = (1..10).map {
            closedTrade(1, it, profitAbs = 5.0).copy(openRate = 100.0, closeRate = 105.0, maxRate = 106.0, minRate = 100.0 - it)
        }
        val loser = closedTrade(1, 11, profitAbs = -50.0).copy(openRate = 100.0, closeRate = 50.0, maxRate = 101.0, minRate = 50.0)
        val all = (winners + loser).map { assertNotNull(it.excursion()) }
        assertEquals(9.0, assertNotNull(nineInTenWithin(all, ExcursionMode.WORST)), 1e-9)
        assertNull(nineInTenWithin(all, ExcursionMode.BEST)) // one loser
        assertEquals(50.0, all.last().movePct(ExcursionMode.WORST), 1e-9)
        assertEquals(1.0, all.last().movePct(ExcursionMode.BEST), 1e-9)
        assertEquals(-50.0, all.last().closedPct, 1e-9)
    }

    @Test
    fun aShortsExcursionIsMirrored() {
        val short = closedTrade(1, 1, profitAbs = 5.0, isShort = true)
            .copy(openRate = 100.0, closeRate = 95.0, maxRate = 103.0, minRate = 90.0)
        val e = assertNotNull(short.excursion())
        assertEquals(10.0, e.movePct(ExcursionMode.BEST), 1e-9)
        assertEquals(3.0, e.movePct(ExcursionMode.WORST), 1e-9)
        assertEquals(5.0, e.closedPct, 1e-9)
        assertNull(short.copy(maxRate = null).excursion())
    }
}
