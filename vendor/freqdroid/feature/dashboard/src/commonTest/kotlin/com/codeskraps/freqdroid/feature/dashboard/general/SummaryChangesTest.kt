package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SummaryChangesTest {

    @Test
    fun upIsGoodForProfit() {
        assertEquals(Change("↑", "4.20 pts", true), pointsChange(58.2, 54.0))
    }

    @Test
    fun upIsBadForDrawdown() {
        assertEquals(Change("↓", "1.50 pts", true), pointsChange(3.5, 5.0, Better.DOWN))
        assertEquals(false, pointsChange(6.0, 5.0, Better.DOWN).good)
    }

    @Test
    fun aCountIsNeitherGoodNorBad() {
        assertNull(changeOf(12.0, 9.0, Better.NEITHER).good)
    }

    @Test
    fun whatRoundsToNothingIsTheSame() {
        val same = pointsChange(50.001, 50.0)
        assertEquals("=", same.arrow)
        assertEquals("= same", same.text)
        assertNull(same.good)
    }

    @Test
    fun theDatesSayBothYearsOnlyWhenTheyDiffer() {
        fun ms(s: String) = tradeTimeMs(s)!!
        assertEquals("Jun 22 – Sep 21, 2026", windowLabel(PeriodWindow(ms("2026-06-22 00:00:00"), ms("2026-09-21 23:59:59"))))
        assertEquals("Dec 1, 2025 – Jan 31, 2026", windowLabel(PeriodWindow(ms("2025-12-01 00:00:00"), ms("2026-01-31 23:59:59"))))
    }
}
