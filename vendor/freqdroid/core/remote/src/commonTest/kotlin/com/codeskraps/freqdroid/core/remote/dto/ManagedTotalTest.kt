package com.codeskraps.freqdroid.core.remote.dto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManagedTotalTest {

    @Test
    fun countsAllOfTheBotsCurrenciesAndNoOthers() {
        val balances = BalancesDto(
            currencies = listOf(
                // tradable_balance_ratio 0.99: the history counts all 1,000.
                CurrencyBalanceDto(currency = "USDT", estStake = 1_000.0, estStakeBot = 990.0, isBotManaged = true),
                CurrencyBalanceDto(currency = "ETH", estStake = 200.0, estStakeBot = 200.0, isBotManaged = true),
                CurrencyBalanceDto(currency = "BNB", estStake = 50.0, estStakeBot = 0.0, isBotManaged = false)
            ),
            total = 1_250.0,
            totalBot = 1_190.0
        )
        assertEquals(1_200.0, balances.managedTotal())
    }

    @Test
    fun unknownOnABotThatDoesNotSay() {
        assertNull(BalancesDto(currencies = listOf(CurrencyBalanceDto(currency = "USDT", estStake = 1.0))).managedTotal())
    }
}
