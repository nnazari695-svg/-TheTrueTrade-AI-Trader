package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals

class UtcOffsetLabelTest {
    private val hour = 3_600_000L

    @Test
    fun zeroIsPlainUtc() = assertEquals("UTC", utcOffsetLabel(0L))

    @Test
    fun wholeHours() {
        assertEquals("UTC+1", utcOffsetLabel(hour))
        assertEquals("UTC-5", utcOffsetLabel(-5 * hour))
    }

    @Test
    fun halfAndQuarterHours() {
        assertEquals("UTC+5:30", utcOffsetLabel(5 * hour + 30 * 60_000L))
        assertEquals("UTC+5:45", utcOffsetLabel(5 * hour + 45 * 60_000L))
        assertEquals("UTC-3:30", utcOffsetLabel(-(3 * hour + 30 * 60_000L)))
    }
}
