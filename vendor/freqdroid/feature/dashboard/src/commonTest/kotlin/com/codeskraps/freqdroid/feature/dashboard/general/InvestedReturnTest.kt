package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.feature.dashboard.bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class InvestedReturnTest {

    private fun info(id: Long, currency: String, profit: Double) =
        BotGeneralInfo(bot = bot(id), stakeCurrency = currency, profitAllCoin = profit)

    private fun capital(amount: Double) = BalanceInfo(startingCapital = amount)

    @Test
    fun aProfitIsItsShareOfWhatItsAllWorth() {
        val r = InvestedReturn("USDT", 1000.0, 250.0)
        assertEquals(1250.0, r.worth)
        assertEquals(25.0, r.pct, 1e-9)
        assertEquals(0.2, r.slice, 1e-9)
    }

    @Test
    fun aLossIsItsShareOfWhatWasInvestedAndNeverMoreThanTheRing() {
        val r = InvestedReturn("USDT", 1000.0, -250.0)
        assertTrue(r.isLoss)
        assertEquals(-25.0, r.pct, 1e-9)
        assertEquals(0.25, r.slice, 1e-9)
        assertEquals(1.0, r.copy(profit = -1200.0).slice)
    }

    @Test
    fun botsAddUpPerStakeCurrency() {
        val infos = listOf(info(1, "USDT", 100.0), info(2, "BTC", 0.1), info(3, "USDT", -40.0))
        val balances = mapOf(1L to capital(1000.0), 2L to capital(1.0), 3L to capital(500.0))
        assertEquals(
            listOf(InvestedReturn("USDT", 1500.0, 60.0), InvestedReturn("BTC", 1.0, 0.1)),
            investedReturns(infos, balances)
        )
    }

    @Test
    fun aCurrencyWithAnUnknownCapitalIsLeftOut() {
        val infos = listOf(info(1, "USDT", 100.0), info(2, "BTC", 0.1), info(3, "USDT", 40.0))
        val balances = mapOf(1L to capital(1000.0), 2L to capital(1.0), 3L to capital(0.0))
        assertEquals(listOf("BTC"), investedReturns(infos, balances).map { it.currency })
        assertTrue(investedReturns(infos, emptyMap()).isEmpty())
    }
}
