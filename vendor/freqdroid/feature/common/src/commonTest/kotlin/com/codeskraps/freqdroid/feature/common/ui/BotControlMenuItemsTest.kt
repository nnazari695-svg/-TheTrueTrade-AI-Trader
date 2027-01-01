package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BotControlMenuItemsTest {

    private fun enabled(state: String): Map<String, Boolean> =
        botControlMenuItems(1L, "Bot", state, onAction = {}).associate { it.label to it.enabled }

    @Test
    fun runningBotCanStopOrPause() {
        val e = enabled("running")
        assertEquals(false, e["Start Trading"])
        assertEquals(true, e["Stop Trading"])
        assertEquals(true, e["Pause"])
    }

    @Test
    fun pausedBotCanResumeOrStopButNotPauseAgain() {
        val e = enabled("paused")
        assertEquals(true, e["Start Trading"])
        assertEquals(true, e["Stop Trading"])
        assertEquals(false, e["Pause"])
    }

    @Test
    fun stoppedBotCanStartOrStartPaused() {
        val e = enabled("stopped")
        assertEquals(true, e["Start Trading"])
        assertEquals(false, e["Stop Trading"])
        assertEquals(true, e["Pause"])
    }

    @Test
    fun unknownStateEnablesEverything() {
        assertTrue(enabled("").values.all { it })
    }

    @Test
    fun pausingAStoppedBotSaysItStartsWithoutEntries() {
        var action: BotControlAction? = null
        botControlMenuItems(1L, "Bot", "stopped", onAction = { action = it })
            .first { it.label == "Pause" }.onClick()
        val pause = assertIs<BotControlAction.Pause>(action)
        assertTrue(pause.fromStopped)
        assertTrue(botControlConfirmContent(pause).message.startsWith("Start Bot without new entries"))
    }
}
