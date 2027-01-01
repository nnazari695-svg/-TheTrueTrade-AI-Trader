package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BotHealthTest {

    private val nowMs = 1_761_650_000_000L
    private val nowSec = nowMs / 1000

    @Test
    fun recentLoopIsHealthy() {
        val h = BotHealth(lastProcessTs = nowSec - 10, botStartTs = nowSec - 86_400)
        assertFalse(h.isStalled(nowMs, "running"))
    }

    @Test
    fun runningBotSilentForMinutesIsStalled() {
        val h = BotHealth(lastProcessTs = nowSec - 6 * 60, botStartTs = null)
        assertTrue(h.isStalled(nowMs, "running"))
        assertTrue(h.isStalled(nowMs, "RUNNING"))
    }

    @Test
    fun pausedBotStillLoopsSoItCanStall() {
        // FreqTrade's worker processes RUNNING and PAUSED alike; paused only skips new entries.
        val h = BotHealth(lastProcessTs = nowSec - 6 * 60, botStartTs = null)
        assertTrue(h.isStalled(nowMs, "paused"))
        assertFalse(BotHealth(lastProcessTs = nowSec - 10, botStartTs = null).isStalled(nowMs, "paused"))
    }

    @Test
    fun stoppedOrUnknownStateNeverWarns() {
        val h = BotHealth(lastProcessTs = nowSec - 3_600, botStartTs = null)
        assertFalse(h.isStalled(nowMs, "stopped"))
        assertFalse(h.isStalled(nowMs, "reload_config"))
        assertFalse(h.isStalled(nowMs, null))
    }

    @Test
    fun noLoopYetIsNotStalled() {
        assertFalse(BotHealth(lastProcessTs = null, botStartTs = null).isStalled(nowMs, "running"))
        assertFalse(BotHealth(lastProcessTs = 0, botStartTs = null).isStalled(nowMs, "running"))
    }
}
