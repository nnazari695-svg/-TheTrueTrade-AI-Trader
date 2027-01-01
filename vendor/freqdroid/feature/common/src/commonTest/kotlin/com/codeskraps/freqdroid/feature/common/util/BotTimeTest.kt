package com.codeskraps.freqdroid.feature.common.util

import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone.LOCAL
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone.UTC
import kotlin.test.Test
import kotlin.test.assertEquals

class BotTimeTest {
    private val hour = 3_600_000L
    private val madridWinter: (Long) -> Long = { hour }
    private val newYork: (Long) -> Long = { -5 * hour }
    private val kolkata: (Long) -> Long = { 5 * hour + 30 * 60_000L }
    private val phoneOnUtc: (Long) -> Long = { 0L }

    // The test bot's /status: open_date "2026-12-01 18:59:48", open_timestamp 1796151588865.
    private val openDate = "2026-12-01 18:59:48"

    /** 2026-12-04 09:30:00 UTC: "this year" is 2026. */
    private val now = 1_796_376_600_000L

    private fun bot(date: String, zone: DisplayTimeZone, offset: (Long) -> Long, seconds: Boolean = false) =
        formatBotTime(date, zone, seconds, offsetOf = offset, nowMs = now)

    @Test
    fun utcIsTheBotsTimeWhateverThePhoneAndSaysSo() {
        assertEquals("Dec 1, 18:59 UTC", bot(openDate, UTC, madridWinter))
        assertEquals("Dec 1, 18:59 UTC", bot(openDate, UTC, newYork))
    }

    @Test
    fun thePhonesTimeIsPlain() {
        assertEquals("Dec 1, 19:59", bot(openDate, LOCAL, madridWinter))
        assertEquals("Dec 1, 13:59", bot(openDate, LOCAL, newYork))
        assertEquals("Dec 2, 00:29", bot(openDate, LOCAL, kolkata))
        assertEquals("Dec 1, 18:59", bot(openDate, LOCAL, phoneOnUtc))
    }

    @Test
    fun secondsOnlyWhenAskedFor() {
        assertEquals("Dec 1, 18:59:48 UTC", bot(openDate, UTC, madridWinter, seconds = true))
        assertEquals("Dec 1, 19:59:48", bot(openDate, LOCAL, madridWinter, seconds = true))
    }

    @Test
    fun thePhonesTimeUsesTheOffsetAtThatMoment() {
        val summer = 1_782_900_000_000L // 2026-07-01 10:00:00 UTC
        val madrid: (Long) -> Long = { if (it == summer) 2 * hour else hour }
        assertEquals("Jul 1, 12:00", formatBotTime(summer, LOCAL, offsetOf = madrid, nowMs = now))
        assertEquals("Dec 1, 19:59", bot(openDate, LOCAL, madrid))
    }

    @Test
    fun theYearOnlyOutsideThisYear() {
        assertEquals("Dec 31 2025, 23:30 UTC", bot("2025-12-31 23:30:00", UTC, madridWinter))
        assertEquals("Jan 1, 00:30", bot("2025-12-31 23:30:00", LOCAL, madridWinter))
        assertEquals("Feb 29 2028, 19:00", bot("2028-03-01 00:00:00", LOCAL, newYork))
    }

    @Test
    fun thisYearIsTheDisplayZones() {
        // 2026-12-31 23:30 UTC is already 2027 in Madrid.
        val newYearsEve = 1_798_759_800_000L
        assertEquals("Dec 31 2026, 23:30 UTC",
            formatBotTime("2026-12-31 23:30:00", UTC, offsetOf = madridWinter, nowMs = newYearsEve + hour))
        assertEquals("Jan 1, 00:30",
            formatBotTime("2026-12-31 23:30:00", LOCAL, offsetOf = madridWinter, nowMs = newYearsEve))
    }

    @Test
    fun epochMillisAsTheOrdersAndFillsHaveThem() {
        assertEquals("Dec 1, 18:59 UTC", formatBotTime(1_796_151_588_865L, UTC, offsetOf = madridWinter, nowMs = now))
        assertEquals("Dec 1, 19:59", formatBotTime(1_796_151_588_865L, LOCAL, offsetOf = madridWinter, nowMs = now))
        assertEquals("Dec 31 1969, 19:00", formatBotTime(0L, LOCAL, offsetOf = newYork, nowMs = now))
    }

    @Test
    fun withoutTheMark() {
        assertEquals("Dec 1, 18:59", formatBotTime(openDate, UTC, withZone = false, offsetOf = madridWinter, nowMs = now))
        assertEquals("2026-12-01", formatBotTime("2026-12-01", UTC, withZone = false, offsetOf = madridWinter, nowMs = now))
    }

    @Test
    fun whatDoesNotParseIsShownAsItCameMarkedUtc() {
        assertEquals("", bot("", LOCAL, madridWinter))
        assertEquals("2026-12-01 UTC", bot("2026-12-01", LOCAL, madridWinter))
    }
}
