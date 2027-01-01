package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Fill
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FetchAndSaveTradesUseCaseTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private val remote = FakeTradeRemote()
    private val local = FakeTradeLocal()
    private val fetchAndSave = FetchAndSaveTradesUseCase(
        remote, local, SyncTradesUseCase(remote, local, FakeBotLocal(listOf(bot)))
    )

    @Test
    fun justClosedTradeMovesToClosedInsteadOfVanishing() = runTest {
        remote.closed[bot.id] = mutableListOf(trade(bot.id, 1, isOpen = false))
        local.saveTrades(listOf(trade(bot.id, 1, isOpen = false), trade(bot.id, 2, isOpen = true)))

        // Trade 2 closes on the bot: gone from /status, now in /trades.
        remote.open[bot.id] = emptyList()
        remote.closed.getValue(bot.id) += trade(bot.id, 2, isOpen = false)
        fetchAndSave()

        assertEquals(emptySet(), local.openIds(bot.id))
        assertEquals(setOf(1, 2), local.closedIds(bot.id))
    }

    @Test
    fun tradeDeletedOnTheBotIsPruned() = runTest {
        local.saveTrades(listOf(trade(bot.id, 5, isOpen = true)))
        remote.open[bot.id] = emptyList()
        fetchAndSave()
        assertTrue(local.openIds(bot.id).isEmpty())
    }

    @Test
    fun openTradesFillsAreSaved() = runTest {
        remote.open[bot.id] = listOf(trade(bot.id, 3, isOpen = true))
        remote.openFills[bot.id] = listOf(fill(bot.id, 3, "o1"))
        fetchAndSave(bot.id)
        assertEquals(listOf("o1"), local.fills.map { it.orderId })
    }

    @Test
    fun fillsOfATradeDeletedOnTheBotGoWithIt() = runTest {
        local.saveTrades(listOf(trade(bot.id, 5, isOpen = true)))
        local.saveFills(listOf(fill(bot.id, 5, "o5")))
        remote.open[bot.id] = emptyList()
        fetchAndSave()
        assertTrue(local.fills.isEmpty())
    }

    private fun fill(botId: Long, tradeId: Int, orderId: String) = Fill(
        botId = botId, tradeId = tradeId, pair = "BTC/USDT", isShort = false, orderId = orderId,
        side = "buy", amount = 1.0, safePrice = 100.0, orderTimestamp = 0L, orderTag = null
    )

    @Test
    fun singleBotFetchOnlyQueriesThatBot() = runTest {
        remote.open[bot.id] = listOf(trade(bot.id, 3, isOpen = true))
        fetchAndSave(bot.id)
        assertEquals(bot.id, remote.openFetchedFor)
        assertEquals(setOf(3), local.openIds(bot.id))
    }
}
