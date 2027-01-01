package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * FreqTrade's `open_date` / `close_date` are UTC without a zone; the "since" duration on a trade
 * card compares them with the phone's clock (epoch millis), so they must parse as UTC whatever
 * the phone's time zone.
 */
class TradeTimeTest {

    @Test
    fun freqTradeDatesParseAsUtc() {
        // The test bot's /status: open_date "2026-12-01 18:59:48", open_timestamp 1796151588865.
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01 18:59:48"))
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01T18:59:48.865+00:00"))
        assertEquals(0L, parseDateToEpochMs("1970-01-01 00:00:00"))
        assertEquals(1_835_481_599_000L, parseDateToEpochMs("2028-02-29 23:59:59"))
        assertNull(parseDateToEpochMs("2026-12-01"))
    }

    @Test
    fun closedTradeDuration() {
        assertEquals("1d 15h 43m", tradeDuration("2026-12-01 18:59:48", "2026-12-03 10:42:50"))
        assertEquals("2h 0m", tradeDuration("2026-12-31 23:30:00", "2027-01-01 01:30:00"))
        assertEquals("5m", tradeDuration("2026-12-03 10:00:00", "2026-12-03 10:05:59"))
        assertNull(tradeDuration("2026-12-03 10:00:00", "2026-12-03 10:00:00"))
    }

    @Test
    fun openTradeDurationRunsAgainstThePhonesClock() {
        val now = currentTimeMillis()
        val utc = formatUtc(now - (3 * 3_600_000L + 25 * 60_000L))
        assertEquals("3h 25m", tradeDuration(utc, null))
    }

    /** "yyyy-MM-dd HH:mm:ss" in UTC, as FreqTrade writes it. */
    private fun formatUtc(epochMs: Long): String {
        val d = utcDateParts(epochMs)
        val secOfDay = epochMs.floorDiv(1000L).mod(86_400L)
        fun Long.p() = toString().padStart(2, '0')
        return "${d.year}-${d.month.toLong().p()}-${d.day.toLong().p()} " +
            "${(secOfDay / 3600).p()}:${(secOfDay % 3600 / 60).p()}:${(secOfDay % 60).p()}"
    }
}
