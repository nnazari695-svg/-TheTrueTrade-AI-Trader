package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.openProfitRatioOf
import com.codeskraps.freqdroid.domain.sync.FakeStatsCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ObserveBotStatsUseCaseTest {

    private val first = Bot(id = 7, name = "first", apiUrl = "", username = "", password = "", sortOrder = 0)
    private val second = Bot(id = 3, name = "second", apiUrl = "", username = "", password = "", sortOrder = 1)
    private val unseen = Bot(id = 9, name = "unseen", apiUrl = "", username = "", password = "", sortOrder = 2)
    private val cache = FakeStatsCache()
    private val trades = FakeTradeLocal()
    private val rows = ObserveBotStatsUseCase(FakeBotLocal(listOf(unseen, second, first)), cache, trades)

    @Test
    fun rowsComeFromTheCacheInListOrder() = runTest {
        cache.saveGeneralInfo(
            7,
            BotGeneralInfoSnapshot(
                isLive = true, maxOpenTrades = 4, tradeCount = 12, stakeCurrency = "USDT",
                profitAllCoin = 15.0, profitClosedCoin = 10.0, profitAllRatio = 0.15, profitClosedRatio = 0.1,
                winningTrades = 8, losingTrades = 2,
            ),
            5,
        )
        cache.saveBalance(7, BalanceInfo(total = 1_000.0, stakeCurrency = "USDC"), 1)
        cache.saveStatus(7, BotStatus.ONLINE, 1)
        cache.saveStatus(3, BotStatus.UNAUTHORIZED, 1)
        trades.saveTrades(
            listOf(
                trade(7, 1, isOpen = true).copy(stakeAmount = 300.0, profitRatio = -0.01),
                trade(7, 2, isOpen = true).copy(stakeAmount = 100.0, profitRatio = 0.03),
                trade(3, 1, isOpen = false),
            )
        )

        val list = rows().first()
        assertEquals(listOf(7L, 3L), list.map { it.bot.id })   // nothing cached for 9 yet
        val row = list.first()
        assertEquals(BotStatus.ONLINE, row.status)
        assertEquals(true, row.isLive)
        assertEquals(2, row.openCount)
        assertEquals(4, row.maxCount)
        assertEquals(12, row.totalTrades)
        assertEquals(5.0, row.openProfitAbs, 1e-9)
        assertEquals(0.0, row.openProfitRatio, 1e-9)   // over the stakes, as FreqUI: (-3 + 3) / 400
        assertEquals(10.0, row.closedProfitAbs, 1e-9)
        assertEquals(1_000.0, row.balance, 1e-9)
        assertEquals("USDT", row.stakeCurrency)
        assertEquals(8 to 2, row.winningTrades to row.losingTrades)
        assertEquals(5L, row.updatedAtMs)

        val bare = list.last()
        assertEquals(BotStatus.UNAUTHORIZED, bare.status)
        assertEquals(0, bare.openCount)
        assertEquals(null, bare.updatedAtMs)   // it answered, but never with figures
    }

    @Test
    fun openProfitRatioIsStakeWeightedAndPrefersTotalProfit() {
        val a = trade(1, 1, isOpen = true).copy(stakeAmount = 100.0, profitRatio = -0.05, totalProfitRatio = -0.02)
        val b = trade(1, 2, isOpen = true).copy(stakeAmount = 300.0, profitRatio = 0.01)
        assertEquals((-2.0 + 3.0) / 400.0, openProfitRatioOf(listOf(a, b)), 1e-12)
        assertEquals(0.0, openProfitRatioOf(emptyList()), 1e-12)
    }
}
