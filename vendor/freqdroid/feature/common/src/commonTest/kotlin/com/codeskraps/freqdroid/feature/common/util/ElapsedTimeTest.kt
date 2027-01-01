package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ElapsedTimeTest {

    private fun between(start: String, now: String) = elapsedTime(start, parseDateToEpochMs(now)!!)

    @Test
    fun daysOnlyUnderAMonth() {
        assertEquals("<1d", between("2026-12-14 10:00:00", "2026-12-15 09:59:59"))
        assertEquals("1d", between("2026-12-14 10:00:00", "2026-12-15 10:00:00"))
        assertEquals("30d", between("2026-12-01 10:00:00", "2026-12-31 10:00:00"))
    }

    @Test
    fun monthsAndDays() {
        assertEquals("1mo", between("2026-12-01 10:00:00", "2027-01-01 10:00:00"))
        assertEquals("10mo 14d", between("2026-02-01 10:00:00", "2026-12-16 09:00:00"))
    }

    @Test
    fun yearsAndMonthsWithoutTheDays() {
        assertEquals("1y", between("2025-12-15 10:00:00", "2026-12-15 10:00:00"))
        assertEquals("1y", between("2025-12-15 10:00:00", "2026-12-20 10:00:00"))
        assertEquals("3y 4mo", between("2023-08-01 00:00:00", "2026-12-16 00:00:00"))
    }

    @Test
    fun aStartOnTheLastDayOfALongMonth() {
        assertEquals("28d", between("2026-01-31 00:00:00", "2026-02-28 00:00:00"))
        assertEquals("1mo 1d", between("2026-01-31 00:00:00", "2026-03-01 00:00:00"))
    }

    @Test
    fun betweenTwoDates() {
        assertEquals("1mo 9d", elapsedTime("2026-10-01 10:00:00", "2026-11-10 10:00:00"))
        assertEquals("<1d", elapsedTime("2026-10-01 10:00:00", "2026-10-01 10:00:00"))
        assertNull(elapsedTime("2026-10-01 10:00:00", ""))
        assertNull(elapsedTime("", "2026-10-01 10:00:00"))
        assertNull(elapsedTime("2026-10-02 10:00:00", "2026-10-01 10:00:00"))
    }

    @Test
    fun unparsableOrFutureStart() {
        assertNull(between("", "2026-12-15 10:00:00"))
        assertNull(between("2026-12-16 10:00:00", "2026-12-15 10:00:00"))
    }
}
