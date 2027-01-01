package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetBotKindUseCaseTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private val remote = FakeTradeRemote().apply { closed[1L] = mutableListOf(trade(1, 7, isOpen = false)) }
    private val local = FakeTradeLocal()

    /** Records each [updateBot]. */
    private class Recording(private val inner: FakeBotLocal) : BotLocalDataSource by inner {
        val updated = mutableListOf<Bot>()
        override suspend fun updateBot(bot: Bot) { updated += bot }
    }

    private suspend fun TestScope.move(from: Bot, to: BotKind): List<Bot> {
        val bots = Recording(FakeBotLocal(listOf(from)))
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        SetBotKindUseCase(bots, SyncNewBotTradesUseCase(SyncTradesUseCase(remote, local, bots), scope))(from.id, to)
        advanceUntilIdle()
        scope.cancel()
        return bots.updated
    }

    @Test
    fun aBotMovedToBacktestSyncsNothing() = runTest {
        assertEquals(listOf(BotKind.BACKTEST), move(bot, BotKind.BACKTEST).map { it.kind })
        assertTrue(local.closedIds(1).isEmpty())
    }

    @Test
    fun aServerMovedBackToBotsGetsItsTrades() = runTest {
        assertEquals(listOf(BotKind.TRADING), move(bot.copy(kind = BotKind.BACKTEST), BotKind.TRADING).map { it.kind })
        assertEquals(setOf(7), local.closedIds(1))
    }

    @Test
    fun theSameKindChangesNothing() = runTest {
        assertTrue(move(bot, BotKind.TRADING).isEmpty())
        assertTrue(local.closedIds(1).isEmpty())
    }
}
