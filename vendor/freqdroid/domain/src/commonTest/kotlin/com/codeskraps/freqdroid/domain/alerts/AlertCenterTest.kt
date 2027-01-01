package com.codeskraps.freqdroid.domain.alerts

import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.AlertGroup
import com.codeskraps.freqdroid.domain.model.AlertKind
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import com.codeskraps.freqdroid.domain.usecase.FakeBotLocal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AlertCenterTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private class Source : BotEventSource {
        override val events: SharedFlow<BotEvent> = MutableSharedFlow()
        override val connected = MutableStateFlow<Set<Long>>(emptySet())
        override val alerts = MutableSharedFlow<BotAlert>()
        var listening = false
        override fun setForeground(foreground: Boolean) = Unit
        override fun setBackgroundListening(listening: Boolean) { this.listening = listening }
    }

    private class Setup(
        val source: Source,
        val prefs: AlertPrefs,
        val center: AlertCenter,
        val shown: MutableList<BotAlert>,
        val catchUps: MutableList<Pair<Long, String>>,
    )

    private fun TestScope.setup(closed: List<Trade> = emptyList(), bots: List<Bot> = listOf(bot(1), bot(2))): Setup {
        val source = Source()
        val prefs = AlertPrefs(SettingsRepositoryImpl(MapSettings(), NtfyDeliveryMode.FOREGROUND_SERVICE))
        val catchUps = mutableListOf<Pair<Long, String>>()
        val center = AlertCenter(
            source = source,
            bots = FakeBotLocal(bots),
            prefs = prefs,
            closedSince = { botId, since -> catchUps += botId to since; closed },
            scope = backgroundScope,
            // Wall clock = virtual time, from 2026-12-18 12:00 UTC.
            clock = { START + testScheduler.currentTime },
        )
        val shown = mutableListOf<BotAlert>()
        backgroundScope.launch { center.popups.collect { shown += it } }
        center.start()
        runCurrent()
        return Setup(source, prefs, center, shown, catchUps)
    }

    @Test
    fun filtersByGroupMutedBotAndPause() = runTest {
        val s = setup()
        assertTrue(s.source.listening)
        s.source.alerts.emit(BotAlert(1, AlertKind.EXIT_FILL, tradeId = 1))
        // Off by default.
        s.source.alerts.emit(BotAlert(1, AlertKind.ENTRY_FILL, tradeId = 2))
        s.prefs.setMuted(2, true)
        s.source.alerts.emit(BotAlert(2, AlertKind.EXIT_FILL, tradeId = 3))
        s.prefs.pauseUntil(START + testScheduler.currentTime + 60_000)
        s.source.alerts.emit(BotAlert(1, AlertKind.WARNING, text = "careful"))
        runCurrent()

        assertEquals(listOf(AlertKind.EXIT_FILL), s.shown.map { it.kind })
        // Paused ones are still listed.
        assertEquals(listOf(AlertKind.WARNING, AlertKind.EXIT_FILL), s.center.recent.value.map { it.kind })

        s.prefs.setEnabled(false)
        runCurrent()
        assertTrue(!s.source.listening)
    }

    @Test
    fun unreachableAfterThreeMinutesThenBack() = runTest {
        val s = setup()
        s.source.connected.value = setOf(1L, 2L)
        runCurrent()
        s.source.connected.value = setOf(2L)
        advanceTimeBy(AlertCenter.UNREACHABLE_AFTER_MS - 1_000)
        assertTrue(s.shown.isEmpty())
        advanceTimeBy(2_000)
        assertEquals(listOf(AlertKind.UNREACHABLE), s.shown.map { it.kind })
        assertEquals(setOf(1L), s.center.unreachable.value)

        s.source.connected.value = setOf(1L, 2L)
        runCurrent()
        assertEquals(listOf(AlertKind.UNREACHABLE, AlertKind.BACK_ONLINE), s.shown.map { it.kind })
        assertTrue(s.center.unreachable.value.isEmpty())
    }

    @Test
    fun aShortDropSaysNothing() = runTest {
        val s = setup()
        s.source.connected.value = setOf(1L)
        runCurrent()
        s.source.connected.value = emptySet()
        advanceTimeBy(30_000)
        s.source.connected.value = setOf(1L)
        advanceTimeBy(AlertCenter.UNREACHABLE_AFTER_MS * 2)
        assertTrue(s.shown.isEmpty())
        assertTrue(s.catchUps.isEmpty())
    }

    @Test
    fun aDisabledBotIsNotUnreachable() = runTest {
        val s = setup(bots = listOf(bot(1, enabled = false)))
        s.source.connected.value = setOf(1L)
        runCurrent()
        s.source.connected.value = emptySet()
        advanceTimeBy(AlertCenter.UNREACHABLE_AFTER_MS * 2)
        assertTrue(s.shown.isEmpty())
    }

    @Test
    fun reconnectingAfterAGapCatchesUpWithoutRepeats() = runTest {
        val s = setup(closed = listOf(closed(7, 2.0), closed(8, -1.0), closed(9, 0.5)))
        s.source.connected.value = setOf(1L)
        runCurrent()
        // Trade 9 closed while connected: already told.
        s.source.alerts.emit(BotAlert(1, AlertKind.EXIT_FILL, tradeId = 9))
        runCurrent()
        s.source.connected.value = emptySet()
        runCurrent()
        advanceTimeBy(10 * 60_000)
        s.source.connected.value = setOf(1L)
        runCurrent()

        assertEquals(listOf(1L to "2026-12-18T12:00:00"), s.catchUps)
        val summary = s.shown.last()
        assertEquals(AlertKind.CATCH_UP, summary.kind)
        assertEquals(2, summary.count)
        assertEquals(1.0, summary.profitAmount)
        assertEquals("USDT", summary.currency)
    }

    @Test
    fun theClockJumpingMeansTheComputerSlept() = runTest {
        var now = START
        val source = Source()
        val prefs = AlertPrefs(SettingsRepositoryImpl(MapSettings(), NtfyDeliveryMode.FOREGROUND_SERVICE))
        val catchUps = mutableListOf<String>()
        val center = AlertCenter(source, FakeBotLocal(listOf(bot(1))), prefs, { _, since -> catchUps += since; emptyList() }, backgroundScope, { now })
        center.start()
        source.connected.value = setOf(1L)
        runCurrent()
        now += AlertCenter.HEARTBEAT_MS
        advanceTimeBy(AlertCenter.HEARTBEAT_MS + 1)
        assertTrue(catchUps.isEmpty())
        // An hour asleep: the loop wakes once, the wall clock has moved on.
        now += 60 * 60_000
        advanceTimeBy(AlertCenter.HEARTBEAT_MS)
        assertEquals(listOf("2026-12-18T12:00:30"), catchUps)
    }

    @Test
    fun oneMissedTradeIsToldAsItself() {
        val alert = AlertCenter.summarise(1, listOf(closed(7, 2.0)))!!
        assertEquals(AlertKind.EXIT_FILL, alert.kind)
        assertEquals("BTC/USDT", alert.pair)
        assertEquals(2.0, alert.profitAmount)
        assertNull(AlertCenter.summarise(1, emptyList()))
    }

    @Test
    fun mixedCurrenciesAddNoProfitUp() {
        val alert = AlertCenter.summarise(1, listOf(closed(1, 1.0), closed(2, 1.0).copy(pair = "ETH/BTC")))!!
        assertEquals(2, alert.count)
        assertNull(alert.profitAmount)
        assertNull(alert.currency)
    }

    @Test
    fun groupsStartFromTheirDefaultsAndRoundTrip() {
        assertEquals(AlertGroup.entries.filter { it.onByDefault }.toSet(), AlertPrefs.decodeGroups(""))
        val some = setOf(AlertGroup.ENTRIES, AlertGroup.BOT)
        assertEquals(some, AlertPrefs.decodeGroups(AlertPrefs.encodeGroups(some)))
        // A group added later starts at its default.
        assertEquals(setOf(AlertGroup.EXITS, AlertGroup.BOT, AlertGroup.PROTECTIONS, AlertGroup.CANCELS), AlertPrefs.decodeGroups("ENTRIES:0,STRATEGY:0"))
    }

    private companion object {
        /** 2026-12-18T12:00:00Z */
        const val START = 1_797_595_200_000L

        fun bot(id: Long, enabled: Boolean = true) =
            Bot(id = id, name = "Bot $id", apiUrl = "http://bot$id", username = "u", password = "p", isEnabled = enabled)

        fun closed(id: Int, profit: Double) = Trade(
            botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
            openDate = "2026-12-18 11:00:00", closeDate = "2026-12-18 12:05:00",
            openRate = 97_000.0, closeRate = 98_000.0, profitAbs = profit,
            profitRatio = profit / 100, isOpen = false, leverage = null, isShort = false, enterTag = null,
            exitReason = "roi",
        )
    }
}
