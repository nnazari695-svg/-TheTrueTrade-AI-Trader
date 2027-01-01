package com.codeskraps.freqdroid.feature.dashboard.balance

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import kotlin.test.Test
import kotlin.test.assertEquals

class MergeBalancesTest {

    private fun coin(currency: String, available: Double, estStake: Double, stake: String) =
        CurrencyBalance(currency, available, estStake, stake, isPosition = currency != stake)

    private val usdtBotA = BalanceInfo(
        currencies = listOf(coin("USDT", 900.0, 900.0, "USDT"), coin("ETH", 0.05, 100.0, "USDT")),
        total = 1_000.0, stakeCurrency = "USDT", startingCapitalRatio = 0.10,
    )
    private val usdtBotB = BalanceInfo(
        currencies = listOf(coin("USDT", 3_000.0, 3_000.0, "USDT")),
        total = 3_000.0, stakeCurrency = "USDT", startingCapitalRatio = -0.02,
    )
    private val btcBot = BalanceInfo(
        currencies = listOf(coin("BTC", 0.4, 0.4, "BTC"), coin("ETH", 2.0, 0.1, "BTC")),
        total = 0.5, stakeCurrency = "BTC", startingCapitalRatio = 0.05,
    )

    @Test
    fun singleStakeCurrencyMergesIntoOneBalance() {
        val merged = mergeBalancesByStakeCurrency(listOf(usdtBotA, usdtBotB)).single()

        assertEquals("USDT", merged.stakeCurrency)
        assertEquals(4_000.0, merged.total)
        assertEquals(3_900.0, merged.currencies.single { it.currency == "USDT" }.available)
        // Weighted by total: (0.10 * 1000 - 0.02 * 3000) / 4000
        assertEquals(0.01, merged.startingCapitalRatio, 1e-12)
    }

    @Test
    fun mixedStakeCurrenciesGetOneBalanceEach() {
        val merged = mergeBalancesByStakeCurrency(listOf(usdtBotA, btcBot, usdtBotB))

        assertEquals(listOf("USDT", "BTC"), merged.map { it.stakeCurrency })
        val (usdt, btc) = merged
        assertEquals(4_000.0, usdt.total)
        assertEquals(0.5, btc.total)
        assertEquals(0.05, btc.startingCapitalRatio, 1e-12)
        // ETH held by both kinds of bot stays apart: its est. stake is in USDT for one and BTC for the other.
        assertEquals(100.0, usdt.currencies.single { it.currency == "ETH" }.estStake)
        assertEquals(0.1, btc.currencies.single { it.currency == "ETH" }.estStake)
    }

    @Test
    fun noBalancesGiveNoSections() {
        assertEquals(emptyList(), mergeBalancesByStakeCurrency(emptyList()))
    }

    private fun bot(id: Long) = Bot(id = id, name = "b$id", apiUrl = "", username = "", password = "")

    private fun waitingEntry(botId: Long, stake: Double) = Trade(
        botId = botId, tradeId = 1, pair = "ETH/USDT", stakeAmount = stake, amount = 0.0,
        openDate = "2026-12-01 18:00:00", closeDate = null, openRate = 2000.0, closeRate = null,
        profitAbs = 0.0, profitRatio = 0.0, isOpen = true, leverage = 1.0, isShort = false,
        enterTag = null, exitReason = null
    )

    @Test
    fun openOrderStakeIsSummedPerStakeCurrency() {
        val perBot = listOf(bot(1) to usdtBotA, bot(2) to usdtBotB, bot(3) to btcBot)
        val trades = listOf(waitingEntry(1, 50.0), waitingEntry(2, 25.0), waitingEntry(9, 1_000.0))

        // Bot 9 isn't in scope; the BTC bot has no orders, so it's left out.
        assertEquals(mapOf("USDT" to 75.0), openOrderStakeByCurrency(perBot, trades))
    }
}
