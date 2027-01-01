package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ResyncBotUseCaseTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private val other = Bot(id = 2, name = "other", apiUrl = "http://other", username = "u", password = "p")
    private val remote = FakeTradeRemote()
    private val local = FakeTradeLocal()
    private val bots = FakeBotLocal(listOf(bot, other)) { id ->
        local.trades.value = local.trades.value.filterNot { it.botId == id }
    }
    private val sync = SyncTradesUseCase(remote, local, bots)
    private val resync = ResyncBotUseCase(bots, sync, FetchAndSaveTradesUseCase(remote, local, sync))

    @Test
    fun botRestartedOnAFreshDatabaseShowsOnlyItsNewTrades() = runTest {
        // The old database had 1..300 closed and 301 open; the new one has 1..5 closed, 6 open.
        local.saveTrades((1..300).map { trade(bot.id, it, isOpen = false) } + trade(bot.id, 301, isOpen = true))
        remote.closed[bot.id] = (1..5).map { trade(bot.id, it, isOpen = false) }.toMutableList()
        remote.open[bot.id] = listOf(trade(bot.id, 6, isOpen = true))

        // A normal sync keeps the old history: the local count already covers the remote's.
        sync(bot.id)
        assertEquals(300, local.closedIds(bot.id).size)

        resync(bot.id)
        assertEquals((1..5).toSet(), local.closedIds(bot.id))
        assertEquals(setOf(6), local.openIds(bot.id))
    }

    @Test
    fun otherBotsAreLeftAlone() = runTest {
        local.saveTrades((1..3).map { trade(other.id, it, isOpen = false) })
        remote.closed[bot.id] = mutableListOf(trade(bot.id, 1, isOpen = false))
        resync(bot.id)
        assertEquals((1..3).toSet(), local.closedIds(other.id))
    }
}
