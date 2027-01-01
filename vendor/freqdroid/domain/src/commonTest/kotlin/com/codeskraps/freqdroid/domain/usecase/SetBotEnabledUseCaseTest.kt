package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetBotEnabledUseCaseTest {

    private val bot = Bot(
        id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p", isEnabled = false
    )
    private val remote = FakeTradeRemote()
    private val local = FakeTradeLocal()

    /** Records each [setEnabled] call. */
    private class RecordingBotLocal(
        private val inner: FakeBotLocal
    ) : BotLocalDataSource by inner {
        val calls = mutableListOf<Pair<Long, Boolean>>()
        override suspend fun setEnabled(id: Long, enabled: Boolean) {
            calls += id to enabled
        }
    }

    private fun useCase(bots: RecordingBotLocal, appScope: CoroutineScope) =
        SetBotEnabledUseCase(
            bots,
            SyncNewBotTradesUseCase(SyncTradesUseCase(remote, local, bots), appScope)
        )

    @Test
    fun reEnablingABotFetchesItsClosedTrades() = runTest {
        remote.closed[bot.id] = (1..3).map { trade(bot.id, it, isOpen = false) }.toMutableList()
        val bots = RecordingBotLocal(FakeBotLocal(listOf(bot)))
        val appScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        useCase(bots, appScope)(bot.id, enabled = true)
        advanceUntilIdle()

        assertEquals(listOf(bot.id to true), bots.calls)
        assertEquals((1..3).toSet(), local.closedIds(bot.id))
        appScope.cancel()
    }

    @Test
    fun disablingABotFetchesNothing() = runTest {
        remote.closed[bot.id] = (1..3).map { trade(bot.id, it, isOpen = false) }.toMutableList()
        val bots = RecordingBotLocal(FakeBotLocal(listOf(bot.copy(isEnabled = true))))
        val appScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        useCase(bots, appScope)(bot.id, enabled = false)
        advanceUntilIdle()

        assertEquals(listOf(bot.id to false), bots.calls)
        assertTrue(local.closedIds(bot.id).isEmpty())
        appScope.cancel()
    }
}
