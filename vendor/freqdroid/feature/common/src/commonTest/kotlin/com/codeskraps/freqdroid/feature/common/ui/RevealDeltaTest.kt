package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class RevealDeltaTest {

    @Test
    fun fullyVisibleChipDoesNotMoveTheRow() {
        assertEquals(0, revealDelta(start = 10, end = 90, viewportStart = 0, viewportEnd = 300))
        assertEquals(0, revealDelta(start = 0, end = 300, viewportStart = 0, viewportEnd = 300))
    }

    @Test
    fun chipCutOffAtTheEndScrollsForwardByTheHiddenPart() {
        assertEquals(40, revealDelta(start = 250, end = 340, viewportStart = 0, viewportEnd = 300))
    }

    @Test
    fun chipCutOffAtTheStartScrollsBackByTheHiddenPart() {
        assertEquals(-30, revealDelta(start = -30, end = 60, viewportStart = 0, viewportEnd = 300))
    }

    @Test
    fun chipWiderThanTheRowShowsItsStart() {
        assertEquals(50, revealDelta(start = 50, end = 500, viewportStart = 0, viewportEnd = 300))
        assertEquals(-20, revealDelta(start = -20, end = 400, viewportStart = 0, viewportEnd = 300))
    }
}
