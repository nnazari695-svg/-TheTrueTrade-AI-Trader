package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals

internal class ClosedTradesViewModelTest : StatsTestBase() {

    @Test
    fun oneCurrencyAtATimeOfTheBotsInScope() = statsTest(bot(1), bot(2)) { rig ->
        rig.trades.trades.value = listOf(
            closedTrade(1, 1), closedTrade(1, 2),
            closedTrade(2, 1).copy(pair = "ETH/BTC"),
        )
        val model = ClosedTradesViewModel(rig.trades, rig.botSource, rig.engine)
        runCurrent()
        assertEquals(listOf("USDT", "BTC"), model.state.value.currencies)
        assertEquals("USDT", model.state.value.currency)
        assertEquals(2, model.state.value.trades.size)

        model.setCurrency("BTC")
        runCurrent()
        assertEquals(listOf(2L), model.state.value.trades.map { it.botId })

        // Bot 1 has none in BTC: its own currency shows.
        model.setScope(1)
        runCurrent()
        assertEquals("USDT", model.state.value.currency)
        assertEquals(2, model.state.value.trades.size)
    }

    @Test
    fun ticksAreRoundAndWrittenWithTheDecimalsTheyNeed() {
        assertEquals(listOf("-5", "0", "5", "10"), niceTicks(-6.0, 12.0, 4).map { it.second })
        assertEquals(listOf("0.00", "0.25", "0.50"), niceTicks(0.0, 0.6, 2).map { it.second })
        assertEquals(listOf("0.0", "0.2", "0.4"), niceTicks(0.0, 0.5, 3).map { it.second })
    }

    @Test
    fun aDaysProfitFitsItsCell() {
        assertEquals(
            listOf("0", "+12k", "+1.2k", "-14", "+3.1", "-0.5", "+0.004", "+0.04", "<.001".let { "-$it" }),
            listOf(0.0, 12_300.0, 1_240.0, -13.9, 3.14, -0.5, 0.0042, 0.04, -0.0001).map(::shortAmount)
        )
    }
}
