package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubtitleLineTest {

    @Test
    fun dotBetweenStateAndTime() {
        val line = ScreenChrome("bot", subtitle = "Running", subtitleDot = Color.Green, subtitleAfterDot = "8s ago").subtitleLine()!!
        assertEquals("Running", line.before)
        assertEquals(Color.Green, line.dot)
        assertEquals("8s ago", line.after)
    }

    @Test
    fun noDotJoinsWithTheUsualSeparator() {
        val line = ScreenChrome("bot", subtitle = "Running", subtitleAfterDot = "8s ago").subtitleLine()!!
        assertEquals("Running · 8s ago", line.before)
        assertNull(line.dot)
        assertNull(line.after)
    }

    @Test
    fun dotWithoutAState() {
        val line = ScreenChrome("bot", subtitleDot = Color.Red, subtitleAfterDot = "now").subtitleLine()!!
        assertNull(line.before)
        assertEquals("now", line.after)
    }

    @Test
    fun noSecondLine() {
        assertNull(ScreenChrome("bot").subtitleLine())
        assertNull(ScreenChrome("bot", subtitle = "", subtitleAfterDot = "").subtitleLine())
    }
}
