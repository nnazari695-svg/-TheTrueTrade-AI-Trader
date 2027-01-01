package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatAgoTest {

    private val now = 1_000_000_000L

    @Test
    fun secondsMinutesHoursDays() {
        assertEquals("now", formatAgo(now - 4_000, now))
        assertEquals("12s ago", formatAgo(now - 12_000, now))
        assertEquals("3m ago", formatAgo(now - 3 * 60_000, now))
        assertEquals("2h ago", formatAgo(now - 2 * 3_600_000, now))
        assertEquals("1d ago", formatAgo(now - 86_400_000, now))
    }

    @Test
    fun aFutureTimeIsNow() {
        assertEquals("now", formatAgo(now + 60_000, now))
    }
}
