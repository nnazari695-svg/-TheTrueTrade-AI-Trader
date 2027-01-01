package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncNewBotTradesUseCaseTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private val remote = FakeTradeRemote()
    private val local = FakeTradeLocal()

    /** Holds every trade-history request until [gate] completes. */
    private class GatedRemote(
        private val inner: FakeTradeRemote,
        private val gate: CompletableDeferred<Unit>
    ) : TradeRemoteDataSource by inner {
        override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage {
            gate.await()
            return inner.fetchTrades(bot, limit, offset)
        }
    }

    @Test
    fun syncKeepsGoingAfterTheScreenThatStartedItCloses() = runTest {
        remote.closed[bot.id] = (1..3).map { trade(bot.id, it, isOpen = false) }.toMutableList()
        val gate = CompletableDeferred<Unit>()
        val sync = SyncTradesUseCase(GatedRemote(remote, gate), local, FakeBotLocal(listOf(bot)))
        // Not backgroundScope: advanceUntilIdle doesn't wait for its work.
        val appScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val syncNewBot = SyncNewBotTradesUseCase(sync, appScope)
        val screenScope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))

        var syncJob: Job? = null
        screenScope.launch { syncJob = syncNewBot(bot.id) }
        runCurrent()            // the bot is saved and its sync is waiting on the bot's API
        screenScope.cancel()    // the Add Bot screen closes
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(syncJob!!.isCompleted && !syncJob!!.isCancelled)
        assertEquals((1..3).toSet(), local.closedIds(bot.id))
        appScope.cancel()
    }
}
