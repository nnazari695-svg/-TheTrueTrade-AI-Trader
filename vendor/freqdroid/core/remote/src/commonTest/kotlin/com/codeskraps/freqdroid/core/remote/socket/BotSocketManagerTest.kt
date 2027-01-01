package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.model.DemoBot
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BotSocketManagerTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")

    /** Each attempt runs the next script; the last one repeats. Records when and how it was opened. */
    private class FakeTransport(private val clock: () -> Long, vararg scripts: suspend kotlinx.coroutines.flow.FlowCollector<SocketFrame>.() -> Unit) :
        BotSocketTransport {
        private val scripts = scripts.toList()
        val attempts = mutableListOf<Pair<Long, Boolean>>()
        var open = 0
        override fun open(bot: Bot, renewToken: Boolean): Flow<SocketFrame> = flow {
            attempts += clock() to renewToken
            open++
            try {
                scripts[minOf(attempts.size - 1, scripts.size - 1)].invoke(this)
            } finally {
                open--
            }
        }
    }

    private class Bots(initial: List<Bot>) : BotLocalDataSource {
        val bots = MutableStateFlow(initial)
        override fun observeBots(): Flow<List<Bot>> = bots
        override suspend fun getBots() = bots.value
        override suspend fun getEnabledBots() = bots.value.filter { it.isEnabled }
        override suspend fun getBotById(id: Long) = bots.value.firstOrNull { it.id == id }
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot): Long = error("unused")
        override suspend fun setEnabled(id: Long, enabled: Boolean) {}
        override suspend fun deleteBot(id: Long) {}
        override suspend fun hasBots() = true
        override suspend fun updateBotOrder(orderedIds: List<Long>) {}
        override suspend fun updateBotName(id: Long, name: String) {}
        override suspend fun updateBot(bot: Bot) {}
    }

    private fun TestScope.manager(transport: BotSocketTransport, bots: List<Bot> = listOf(bot)) =
        BotSocketManager(Bots(bots), transport, backgroundScope, testScheduler.timeSource)

    private val failing: suspend kotlinx.coroutines.flow.FlowCollector<SocketFrame>.() -> Unit = { error("403") }

    @Test
    fun opensOnlyInTheForegroundAndOnlyForRealEnabledBots() = runTest {
        val transport = FakeTransport({ currentTime }, { emit(SocketFrame.Opened); awaitCancellation() })
        val sockets = manager(
            transport,
            listOf(bot, bot.copy(id = 2, apiUrl = "http://off", isEnabled = false), DemoBot.newBot().copy(id = 3))
        )
        runCurrent()
        assertEquals(0, transport.attempts.size)

        sockets.setForeground(true)
        runCurrent()
        assertEquals(1, transport.attempts.size)
        assertEquals(setOf(1L), sockets.connected.value)

        sockets.setForeground(false)
        runCurrent()
        assertEquals(0, transport.open)
        assertEquals(emptySet(), sockets.connected.value)
    }

    @Test
    fun framesBecomeEvents() = runTest {
        val transport = FakeTransport({ currentTime }, {
            emit(SocketFrame.Opened)
            emit(SocketFrame.Text("""{"type":"exit_fill","data":{}}"""))
            emit(SocketFrame.Text("""{"type":"analyzed_df","data":{}}"""))
            emit(SocketFrame.Text("""{"type":"new_candle","data":["BTC/USDT","1h","spot"]}"""))
            awaitCancellation()
        })
        val sockets = manager(transport)
        val seen = mutableListOf<BotEvent>()
        backgroundScope.launch { sockets.events.collect { seen += it } }
        runCurrent()
        sockets.setForeground(true)
        runCurrent()
        assertEquals(listOf(BotEvent.TradesChanged(1), BotEvent.NewCandle(1, "BTC/USDT", "1h")), seen)
    }

    @Test
    fun listeningForAlertsKeepsThemOpenInTheBackground() = runTest {
        val transport = FakeTransport({ currentTime }, {
            emit(SocketFrame.Opened)
            emit(SocketFrame.Text("""{"type":"exit_fill","trade_id":4,"pair":"XRP/USDT","profit_ratio":0.01,"is_final_exit":true}"""))
            awaitCancellation()
        })
        val sockets = manager(transport)
        val alerts = mutableListOf<com.codeskraps.freqdroid.domain.model.BotAlert>()
        backgroundScope.launch { sockets.alerts.collect { alerts += it } }
        sockets.setBackgroundListening(true)
        runCurrent()
        assertEquals(setOf(1L), sockets.connected.value)
        assertEquals(listOf(4), alerts.map { it.tradeId })

        // In front and back again: still the one socket.
        sockets.setForeground(true)
        runCurrent()
        sockets.setForeground(false)
        runCurrent()
        assertEquals(1, transport.attempts.size)

        sockets.setBackgroundListening(false)
        runCurrent()
        assertEquals(0, transport.open)
    }

    @Test
    fun failedHandshakesBackOffThenWaitTenMinutesWithAFreshToken() = runTest {
        val transport = FakeTransport({ currentTime }, failing)
        manager(transport).setForeground(true)
        advanceTimeBy(6_000L + GIVE_UP_MS + 1)
        assertEquals(
            listOf(0L to false, 2_000L to true, 6_000L to true, 6_000L + GIVE_UP_MS to true),
            transport.attempts
        )
    }

    @Test
    fun aBotWhoseSocketWorkedIsOnlyDownSoItNeverWaitsTenMinutes() = runTest {
        var up = true
        val transport = FakeTransport({ currentTime }, {
            if (!up) error("Connection refused")
            emit(SocketFrame.Opened)
            // Open until the bot goes down.
            while (up) delay(100)
        })
        val sockets = manager(transport)
        sockets.setForeground(true)
        runCurrent()
        up = false
        // Well past three failed handshakes, but under the long wait.
        advanceTimeBy(5 * 60_000)
        up = true
        advanceTimeBy(MAX_RETRY_MS + 1)
        assertEquals(setOf(1L), sockets.connected.value)
    }

    @Test
    fun aHealthySocketThatClosesRetriesSoon() = runTest {
        val transport = FakeTransport(
            { currentTime },
            failing,
            { emit(SocketFrame.Opened); kotlinx.coroutines.delay(HEALTHY_MS) },
            { emit(SocketFrame.Opened); awaitCancellation() }
        )
        val sockets = manager(transport)
        sockets.setForeground(true)
        advanceTimeBy(2_000 + HEALTHY_MS + FIRST_RETRY_MS + 1)
        // Fails at 0; opens at 2 s, closes after 30 s; the next try 2 s later, with the old token.
        assertEquals(listOf(0L to false, 2_000L to true, 2_000L + HEALTHY_MS + FIRST_RETRY_MS to false), transport.attempts)
        assertTrue(1L in sockets.connected.value)
    }
}
