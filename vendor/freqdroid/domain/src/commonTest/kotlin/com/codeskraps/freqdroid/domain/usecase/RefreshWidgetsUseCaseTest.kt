package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.sync.FakeStatsCache
import com.codeskraps.freqdroid.domain.sync.KindFetcher
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.sync.WIDGET_KINDS
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RefreshWidgetsUseCaseTest {

    private object NoEvents : BotEventSource {
        override val events = MutableSharedFlow<BotEvent>()
        override val connected = MutableStateFlow(emptySet<Long>())
        override fun setForeground(foreground: Boolean) = Unit
    }

    @Test
    fun closedTradesAreFetchedOnlyForABotThatHasNewOnes() = runTest {
        val botList = listOf(1L, 2L).map { Bot(id = it, name = "b$it", apiUrl = "", username = "", password = "") }
        val bots = FakeBotLocal(botList)
        val cache = FakeStatsCache()
        val trades = FakeTradeLocal()
        trades.saveTrades(listOf(trade(1, 1, isOpen = false), trade(2, 1, isOpen = false)))
        val reported = mapOf(1L to 1, 2L to 2)   // bot 2 closed one since
        val fetched = mutableListOf<Pair<SyncKind, Long>>()
        val engine = SyncEngine(
            lifecycle = MutableAppLifecycle(false),
            bots = bots,
            fetchers = (WIDGET_KINDS + SyncKind.ClosedTrades).associateWith { kind ->
                KindFetcher { bot, now ->
                    fetched += kind to bot.id
                    if (kind == SyncKind.General) {
                        cache.saveGeneralInfo(
                            bot.id, BotGeneralInfoSnapshot(closedTradeCount = reported.getValue(bot.id)), now
                        )
                    }
                }
            },
            events = NoEvents,
            scope = backgroundScope,
            floors = emptyMap(),
        )

        RefreshWidgetsUseCase(engine, bots, cache, trades)()

        assertEquals(listOf(2L), fetched.filter { it.first == SyncKind.ClosedTrades }.map { it.second })
        WIDGET_KINDS.forEach { kind ->
            assertEquals(setOf(1L, 2L), fetched.filter { it.first == kind }.map { it.second }.toSet())
        }
    }
}
