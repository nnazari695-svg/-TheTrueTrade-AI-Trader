package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.datasource.InMemoryBotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class RunMarketTest : StatsTestBase() {

    private val day = 86_400_000L
    private val market = listOf(1.0, 1.1, 0.8, 1.2, 0.9).mapIndexed { i, worth -> WalletPoint(i * day, worth) }

    @Test
    fun aStretchStartsFromZero() {
        val change = market.changeOver(2 * day, 4 * day)!!
        assertEquals(listOf(0.0, 50.0, 12.5), change.points.map { kotlin.math.round(it.totalQuote * 1000) / 1000 })
        assertEquals(12.5, change.pct, 1e-9)
        assertEquals(0.1, change.amount, 1e-9)
    }

    @Test
    fun aBalanceStaysWhereItWasBetweenItsPoints() {
        val balance = listOf(WalletPoint(0, 100.0), WalletPoint(day, 110.0))
        val change = balance.changeOver(2 * day, 4 * day)!!
        assertEquals(listOf(2 * day to 0.0, 4 * day to 0.0), change.points.map { it.timestampMs to it.totalQuote })
        // None so early: its first value.
        assertEquals(10.0, listOf(WalletPoint(day, 100.0), WalletPoint(2 * day, 110.0)).changeOver(0, 4 * day)!!.pct, 1e-9)
        assertNull(emptyList<WalletPoint>().changeOver(0, day))
        assertNull(listOf(WalletPoint(0, 0.0)).changeOver(0, day))
    }

    @Test
    fun bothLinesFollowThePeriodAndTheSelector() = statsTest {
        val cache = InMemoryBotStatsCacheLocalDataSource()
        cache.saveWalletHistory(BACKTEST_BOT_ID, WalletHistory(listOf(WalletPoint(0, 200.0), WalletPoint(3 * day, 220.0)), null, "USDT"), 0)
        val model = RunMarketViewModel({ market }, cache, end = WalletPoint(5 * day, 240.0))
        // Asked for before the market came.
        model.setPeriod(StatsPeriod.Between(2 * day, 3 * day))
        advanceUntilIdle()
        val shown = model.state.value
        assertEquals(2 to 3, shown.windowStart to shown.windowEnd)
        assertEquals(50.0, shown.marketChange!!.pct, 1e-9)
        assertEquals(10.0, shown.profit!!.pct, 1e-9)
        assertEquals(20.0, shown.profit!!.amount, 1e-9)

        model.setPeriod(StatsPeriod.All)
        assertEquals(-10.0, model.state.value.marketChange!!.pct, 1e-9)
        // The whole run ends with its final balance.
        assertEquals(20.0, model.state.value.profit!!.pct, 1e-9)
        // Never a single moment, at either end.
        model.setWindow(4, 4)
        assertEquals(3 to 4, model.state.value.windowStart to model.state.value.windowEnd)
        model.setWindow(0, 0)
        assertEquals(0 to 1, model.state.value.windowStart to model.state.value.windowEnd)
        // The grid's card stays on the period.
        assertEquals(-10.0, model.state.value.overPeriod().marketChange!!.pct, 1e-9)
    }

    @Test
    fun theLastTradesCloseAfterTheLastCandleCounts() {
        val state = RunMarketState(market, listOf(WalletPoint(0, 100.0), WalletPoint(5 * day, 80.0)), windowStart = 0, windowEnd = 4)
        assertEquals(-20.0, state.profit!!.pct, 1e-9)
        assertEquals(5 * day, state.marketChange!!.points.last().timestampMs)
        assertEquals(-10.0, state.marketChange!!.pct, 1e-9)
        // Not when the selector ends before it.
        assertEquals(0.0, state.copy(windowEnd = 3).profit!!.pct, 1e-9)
    }

    @Test
    fun aServerWithoutItIsNotAFailure() = statsTest {
        var answer: () -> List<WalletPoint>? = { null }
        val model = RunMarketViewModel({ answer() }, InMemoryBotStatsCacheLocalDataSource(), end = WalletPoint(5 * day, 240.0))
        advanceUntilIdle()
        assertFalse(model.state.value.isLoading || model.state.value.failed || model.state.value.hasMarket)
        assertNull(model.state.value.marketChange)
        answer = { error("Connection refused") }
        model.load()
        advanceUntilIdle()
        assertTrue(model.state.value.failed)
        answer = { market }
        model.load()
        advanceUntilIdle()
        assertTrue(model.state.value.hasMarket && !model.state.value.failed)
        assertEquals(-10.0, model.state.value.marketChange!!.pct, 1e-9)
    }
}
