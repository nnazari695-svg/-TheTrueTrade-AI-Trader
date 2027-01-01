package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Pins what [parseDateToEpochMs] accepts: the first 19 characters, space or 'T', read as UTC. */
class ParseDateToEpochMsTest {

    @Test
    fun spaceAndTSeparators() {
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01 18:59:48"))
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01T18:59:48"))
    }

    @Test
    fun suffixAfterTheSecondsIsIgnored() {
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01 18:59:48.865"))
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01T18:59:48Z"))
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01T18:59:48+02:00"))
        assertEquals(1_796_151_588_000L, parseDateToEpochMs("2026-12-01T18:59:48.865123+00:00"))
    }

    @Test
    fun epochAndLeapDays() {
        assertEquals(0L, parseDateToEpochMs("1970-01-01 00:00:00"))
        assertEquals(1_709_164_800_000L, parseDateToEpochMs("2024-02-29 00:00:00"))
        assertEquals(951_782_400_000L, parseDateToEpochMs("2000-02-29 00:00:00"))
        assertEquals(1_835_481_599_000L, parseDateToEpochMs("2028-02-29 23:59:59"))
        assertEquals(1_709_251_200_000L, parseDateToEpochMs("2024-03-01 00:00:00"))
    }

    @Test
    fun yearEnd() {
        assertEquals(1_798_761_599_000L, parseDateToEpochMs("2026-12-31 23:59:59"))
    }

    @Test
    fun unparseableIsNull() {
        assertNull(parseDateToEpochMs(""))
        assertNull(parseDateToEpochMs("2026-12-01"))
        assertNull(parseDateToEpochMs("2026-12-01 18:59"))
        assertNull(parseDateToEpochMs("not a date at all!"))
        assertNull(parseDateToEpochMs("abcd-ef-gh ij:kl:mn"))
        assertNull(parseDateToEpochMs("2026-12-01 18:59:4x"))
    }
}
