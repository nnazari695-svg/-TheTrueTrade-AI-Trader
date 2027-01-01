package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone.LOCAL
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone.UTC
import com.codeskraps.freqdroid.feature.common.util.civil
import com.codeskraps.freqdroid.feature.common.util.daysFromCivil
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimeAxisTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val madridWinter: (Long) -> Long = { hour }

    private fun ms(date: String) = parseDateToEpochMs("$date:00")!!
    private val now = ms("2026-12-16 15:20")

    private fun time(
        start: Long, end: Long = now, zone: DisplayTimeZone = LOCAL, max: Int = 7, offset: (Long) -> Long = { 0L }
    ) = timeAxisTicks(start, end, zone, max, offset, now) { it.size <= max }

    private fun List<AxisTick>.labels() = map { it.label }

    @Test
    fun aDayHasRoundHoursAndItsMidnightAsADate() {
        assertEquals(listOf("16:00", "20:00", "Dec 16", "04:00", "08:00", "12:00"), time(now - day).labels())
    }

    @Test
    fun ticksAreAtTheMomentTheySay() {
        val ticks = time(now - day, offset = madridWinter)
        assertEquals(ms("2026-12-15 23:00"), ticks.single { it.label == "Dec 16" }.at)
    }

    @Test
    fun partOfADayStartsWithItsDate() {
        assertEquals(
            listOf("Dec 16, 10:00", "11:00", "12:00", "13:00", "14:00", "15:00"),
            time(ms("2026-12-16 09:30")).labels()
        )
    }

    @Test
    fun utcIsMarkedOnceOnATime() {
        assertEquals("12:00 UTC", time(now - day, zone = UTC, offset = madridWinter).last().label)
        assertEquals(listOf("Dec 15", "12:00 UTC", "Dec 16"), time(ms("2026-12-15 00:00"), ms("2026-12-16 00:00"), UTC, max = 3).labels())
        assertTrue(time(now - 7 * day, zone = UTC).none { "UTC" in it.label })
    }

    @Test
    fun longerPeriodsHaveDaysWeeksAndMonths() {
        assertEquals(listOf("Dec 10", "Dec 11", "Dec 12", "Dec 13", "Dec 14", "Dec 15", "Dec 16"), time(now - 7 * day).labels())
        assertEquals(listOf("Nov 23", "Nov 30", "Dec 7", "Dec 14"), time(now - 30 * day).labels()) // Mondays
        assertEquals(listOf("Jan", "Mar", "May", "Jul", "Sep", "Nov"), time(ms("2026-01-01 00:00")).labels().map { if (it == "2026") "Jan" else it })
        assertEquals(listOf("Jul 2025", "Oct", "2026", "Apr", "Jul", "Oct"), time(ms("2025-06-20 00:00")).labels())
        assertEquals(listOf("2023", "2024", "2025", "2026"), time(ms("2022-03-01 00:00"), max = 5).labels())
    }

    @Test
    fun daysHaveTheYearWhereItChanges() {
        assertEquals(
            listOf("Dec 30 2025", "Dec 31", "Jan 1 2026", "Jan 2"),
            time(ms("2025-12-29 12:00"), ms("2026-01-02 12:00"), max = 4).labels()
        )
    }

    /** "15:00" again is fine on the next day, "Oct" in the next year: the date or year is between them. */
    private fun List<String>.repeats(): Boolean {
        val seen = mutableSetOf<String>()
        val year = Regex("\\d{4}$")
        for (label in this) {
            if (year.containsMatchIn(label) || (any { ':' in it } && ':' !in label)) seen.removeAll { ':' in it || ' ' !in it && !year.containsMatchIn(it) }
            if (!seen.add(label)) return true
        }
        return false
    }

    @Test
    fun noLabelRepeatsWhateverTheLength() {
        var length = 2 * 60_000L
        while (length < 4_000 * day) {
            for (max in 3..12) {
                val ticks = time(now - length, max = max)
                assertTrue(!ticks.labels().repeats(), "$length ms, $max: ${ticks.labels()}")
                assertTrue(ticks.all { it.at in (now - length)..now })
                assertEquals(ticks.sortedBy { it.at }, ticks)
            }
            length = length * 5 / 4
        }
    }

    @Test
    fun aSingleMomentHasItsDateAndTime() {
        assertEquals(listOf("Dec 16, 15:21"), time(now + 61_000, now + 61_000).labels())
    }

    @Test
    fun daysFromCivilUndoesCivil() {
        for (days in -1_000L..40_000L step 13) {
            val c = civil(days * day)
            assertEquals(days, daysFromCivil(c.year, c.month, c.day))
        }
    }
}
