package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class StatsPeriodTest {

    @Test
    fun yearToDateUpToANewYearsMidnightIsTheYearThatEnded() {
        val end = tradeTimeMs("2026-01-01 00:00:00")!!
        val ytd = StatsPeriod.Last(StatsPeriod.Preset.YEAR_TO_DATE, end)
        assertEquals(PeriodWindow(tradeTimeMs("2025-01-01 00:00:00")!!, end), ytd.window(0))
        assertEquals(ytd, StatsPeriod.decode(ytd.encode()))
    }

    @Test
    fun yearToDateUpToAnEndIsComparedWithTheSameDatesTheYearBefore() {
        val ytd = StatsPeriod.Last(StatsPeriod.Preset.YEAR_TO_DATE, tradeTimeMs("2025-03-31 00:00:00")!!)
        assertEquals(PeriodWindow(tradeTimeMs("2024-01-01 00:00:00")!!, tradeTimeMs("2024-03-30 00:00:00")!!), ytd.previousWindow(0))
    }
    private val day = 86_400_000L
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilliseconds()
    private val now = ms("2026-12-22T12:00:00Z")

    @Test
    fun allHasNothingBefore() {
        assertNull(StatsPeriod.All.previousWindow(now))
    }

    @Test
    fun aPresetComparesWithAsManyDaysJustBefore() {
        val previous = StatsPeriod.Last(StatsPeriod.Preset.THREE_MONTHS).previousWindow(now)
        assertEquals(PeriodWindow(now - 180 * day, now - 90 * day - 1), previous)
    }

    @Test
    fun yearToDateComparesWithTheSameDatesLastYear() {
        val previous = StatsPeriod.Last(StatsPeriod.Preset.YEAR_TO_DATE).previousWindow(now)
        val lastYear = ms("2025-01-01T00:00:00Z")
        assertEquals(PeriodWindow(lastYear, lastYear + (now - ms("2026-01-01T00:00:00Z"))), previous)
    }

    @Test
    fun pickedDaysCompareWithAsManyDaysJustBefore() {
        val from = ms("2026-10-01T00:00:00Z")
        // 1 to 10 October, as the range selector picks them: to the last ms of the 10th.
        val previous = StatsPeriod.Between(from, from + 10 * day - 1).previousWindow(now)
        assertEquals(PeriodWindow(from - 10 * day, from - 1), previous)
    }

    @Test
    fun pickedDaysToNowCompareWithAsLongBefore() {
        val from = ms("2026-12-01T00:00:00Z")
        val previous = StatsPeriod.Between(from, null).previousWindow(now)
        assertEquals(PeriodWindow(from - (now - from), from - 1), previous)
    }

    @Test
    fun thePreviousWindowLeavesOpenTradesOut() {
        val previous = StatsPeriod.Last(StatsPeriod.Preset.MONTH).previousWindow(now)!!
        assertEquals(false, previous.toNow)
    }
}
