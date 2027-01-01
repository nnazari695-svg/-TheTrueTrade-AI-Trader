package com.codeskraps.freqdroid.feature.dashboard

import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.feature.dashboard.logs.logShift
import kotlin.test.Test
import kotlin.test.assertEquals

class LogShiftTest {
    private fun lines(vararg ids: Int) = ids.map { LogEntry("2026-12-03 10:00:${it.toString().padStart(2, '0')}", "INFO", "w", "line $it") }

    @Test
    fun nothingNew() = assertEquals(0, logShift(lines(1, 2, 3), lines(1, 2, 3)))

    @Test
    fun newLinesBelowTheLimit() = assertEquals(0, logShift(lines(1, 2, 3), lines(1, 2, 3, 4, 5)))

    @Test
    fun atTheLimitTheOldestDropOff() = assertEquals(2, logShift(lines(1, 2, 3, 4), lines(3, 4, 5, 6)))

    @Test
    fun nothingInCommon() = assertEquals(3, logShift(lines(1, 2, 3), lines(7, 8)))

    @Test
    fun firstFetch() = assertEquals(0, logShift(emptyList(), lines(1, 2)))

    @Test
    fun aBotRestartEmptiesTheLog() = assertEquals(3, logShift(lines(1, 2, 3), emptyList()))
}
