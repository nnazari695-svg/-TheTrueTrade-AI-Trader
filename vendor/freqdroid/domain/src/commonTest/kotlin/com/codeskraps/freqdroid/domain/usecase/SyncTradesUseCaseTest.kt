package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.sync.ClosedTradesGeneration
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncTradesUseCaseTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private val remote = FakeTradeRemote()
    private val local = FakeTradeLocal()
    private val generation = ClosedTradesGeneration()
    private val sync = SyncTradesUseCase(remote, local, FakeBotLocal(listOf(bot)), generation)

    private fun remoteClosed(ids: IntRange) {
        remote.closed[bot.id] = ids.map { trade(bot.id, it, isOpen = false) }.toMutableList()
    }

    @Test
    fun anUnreachableBotIsReturnedAsAFailure() = runTest {
        remote.tradesFailure = Exception("Unable to resolve host")
        assertEquals("Unable to resolve host", sync(bot.id)[bot.id]?.message)

        remote.tradesFailure = null
        remoteClosed(1..3)
        assertEquals(emptyMap(), sync(bot.id))
        assertEquals((1..3).toSet(), local.closedIds(bot.id))
    }

    @Test
    fun firstSyncFetchesEverything() = runTest {
        remoteClosed(1..1200)
        sync(bot.id)
        assertEquals((1..1200).toSet(), local.closedIds(bot.id))
    }

    @Test
    fun openTradesAloneDoNotSuppressTheFirstFullFetch() = runTest {
        // The open-trade poller can store open trades before the first closed sync completes;
        // that used to count as "has data" and limit the bot to the last 500 trades forever.
        local.saveTrades(listOf(trade(bot.id, 1201, isOpen = true)))
        remoteClosed(1..1200)
        sync(bot.id)
        assertEquals(1200, local.closedIds(bot.id).size)
    }

    @Test
    fun interruptedHistoryIsBackfilled() = runTest {
        remoteClosed(1..1200)
        local.saveTrades((701..1200).map { trade(bot.id, it, isOpen = false) })
        sync(bot.id)
        assertEquals((1..1200).toSet(), local.closedIds(bot.id))
    }

    @Test
    fun upToDateBotOnlyFetchesTheTail() = runTest {
        remoteClosed(1..1200)
        local.saveTrades((1..1200).map { trade(bot.id, it, isOpen = false) })
        remote.tradePageCalls.clear()
        sync(bot.id)
        assertEquals(listOf(1 to 0, 500 to 700), remote.tradePageCalls)
    }

    @Test
    fun theGenerationGoesUpOnlyForNewlyClosedTrades() = runTest {
        remoteClosed(1..3)
        local.saveTrades(listOf(trade(bot.id, 4, isOpen = true)))
        sync(bot.id)
        assertEquals(mapOf(bot.id to 1), generation.generations.value)

        sync(bot.id)                                  // nothing new
        assertEquals(mapOf(bot.id to 1), generation.generations.value)

        remoteClosed(1..4)                            // the open trade closed
        sync(bot.id)
        assertEquals(mapOf(bot.id to 2), generation.generations.value)
        assertEquals(emptySet(), local.openIds(bot.id))
    }
}
