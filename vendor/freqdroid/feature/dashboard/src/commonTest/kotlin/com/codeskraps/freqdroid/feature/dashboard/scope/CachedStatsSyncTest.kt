package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.sync.KindFetcher
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CachedStatsSyncTest {

    private val bots = listOf(
        Bot(id = 1, name = "A", apiUrl = "", username = "", password = ""),
        Bot(id = 2, name = "B", apiUrl = "", username = "", password = ""),
    )

    private class Bots(private val bots: List<Bot>) : BotLocalDataSource {
        override fun observeBots(): Flow<List<Bot>> = MutableStateFlow(bots)
        override suspend fun getBots() = bots
        override suspend fun getEnabledBots() = bots.filter { it.isEnabled }
        override suspend fun getBotById(id: Long): Bot? = bots.firstOrNull { it.id == id }
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot) = 0L
        override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
        override suspend fun deleteBot(id: Long) = Unit
        override suspend fun hasBots() = bots.isNotEmpty()
        override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
        override suspend fun updateBotName(id: Long, name: String) = Unit
        override suspend fun updateBot(bot: Bot) = Unit
    }

    /** A Performance page over a cache of ints: the fetch saves the bot's id times ten. */
    private class Page(scope: TestScope, bots: List<Bot>) {
        val cache = MutableStateFlow<Map<Long, Cached<Int>>>(emptyMap())
        val fetched = mutableListOf<Pair<Long, Long>>()
        var failing = false
        val engine = SyncEngine(
            lifecycle = MutableAppLifecycle(true),
            bots = Bots(bots),
            fetchers = mapOf(SyncKind.Performance to KindFetcher { bot, now ->
                fetched += bot.id to now
                if (failing) error("Couldn't reach ${bot.name}")
                cache.value = cache.value + (bot.id to Cached((bot.id * 10).toInt(), now))
            }),
            events = NoBotEvents,
            scope = scope.backgroundScope,
            floors = emptyMap(),
            clock = { scope.testScheduler.currentTime },
        )
        val sync = CachedStatsSync(Bots(bots), engine, SyncKind.Performance, 30_000) { id ->
            cache.map { it[id] }
        }
    }

    @Test
    fun startingFetchesEveryBotInScopeAndShowsTheCache() = runTest {
        val page = Page(this, bots)
        assertTrue(page.sync.state.first().isLoading)
        page.sync.start()
        runCurrent()
        val state = page.sync.state.first()
        assertEquals(listOf(10, 20), state.perBot.map { it.second })
        assertNull(state.error)

        advanceTimeBy(30_500)
        assertEquals(4, page.fetched.size)
        page.sync.stop()
        advanceTimeBy(120_000)
        assertEquals(4, page.fetched.size)
    }

    @Test
    fun nothingCachedAndEveryBotFailedSaysWhy() = runTest {
        val page = Page(this, bots)
        page.failing = true
        page.sync.start()
        runCurrent()
        val state = page.sync.state.first()
        assertEquals(false, state.isLoading)
        assertEquals("Couldn't reach A", state.error)
    }

    @Test
    fun aScopeFocusesOnlyItsBot() = runTest {
        val page = Page(this, bots)
        page.sync.setScope(2)
        page.sync.start()
        runCurrent()
        assertEquals(listOf(2L), page.fetched.map { it.first })
        assertEquals(listOf(20), page.sync.state.first().perBot.map { it.second })

        page.sync.setScope(null)
        runCurrent()
        assertEquals(listOf(2L, 1L), page.fetched.map { it.first })   // bot 2 is still fresh
        page.sync.stop()
    }
}
