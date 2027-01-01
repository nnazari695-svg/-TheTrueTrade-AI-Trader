package com.codeskraps.freqdroid.feature.dashboard.logs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LogScrollingTest {

    @Test
    fun aWheelNotchScrollsThreeLinesWhateverThePlatformCountsIn() {
        // Desktop and Android count notches; the web passes the browser's 100 pixels.
        assertEquals(3 * 15f, wheelScrollPx(1f, linePx = 15f, perNotch = 1f))
        assertEquals(3 * 15f, wheelScrollPx(100f, linePx = 15f, perNotch = 100f))
        assertEquals(-3 * 15f, wheelScrollPx(-1f, linePx = 15f, perNotch = 1f))
        // A trackpad's small steps scroll a fraction.
        assertEquals(4.5f, wheelScrollPx(0.1f, linePx = 15f, perNotch = 1f), 0.001f)
    }

    @Test
    fun noThumbWhenEverythingFits() {
        assertNull(scrollbarThumb(viewport = 500f, content = 500f, offset = 0f, track = 480f, minLength = 30f))
        assertNull(scrollbarThumb(viewport = 500f, content = 200f, offset = 0f, track = 480f, minLength = 30f))
    }

    @Test
    fun theThumbIsAsLongAsTheShareShownAndMovesWithTheOffset() {
        // A quarter shown: a quarter of the track, at the top, then at the bottom.
        assertEquals(0f to 100f, scrollbarThumb(viewport = 250f, content = 1000f, offset = 0f, track = 400f, minLength = 30f))
        assertEquals(300f to 100f, scrollbarThumb(viewport = 250f, content = 1000f, offset = 750f, track = 400f, minLength = 30f))
        assertEquals(150f to 100f, scrollbarThumb(viewport = 250f, content = 1000f, offset = 375f, track = 400f, minLength = 30f))
    }

    @Test
    fun thousandsOfLinesStillGiveAThumbToGrab() {
        val (start, length) = scrollbarThumb(viewport = 500f, content = 1_000_000f, offset = 999_500f, track = 400f, minLength = 30f)!!
        assertEquals(30f, length)
        assertEquals(370f, start)
    }
}
