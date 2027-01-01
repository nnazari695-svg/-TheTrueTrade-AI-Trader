package com.codeskraps.freqdroid.feature.dashboard.balance

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class BalanceViewModelTest : StatsTestBase() {

    private fun balance(total: Double, stake: String = "USDT") = BalanceInfo(
        currencies = listOf(CurrencyBalance(stake, total, total, stake, false)),
        total = total,
        stakeCurrency = stake,
    )

    private fun StatsRig.model() =
        BalanceViewModel(botSource, cache, trades, engine)

    private fun StatsRig.withBalances() {
        balances[1] = balance(100.0)
        balances[2] = balance(50.0)
        balances[3] = balance(2.0, stake = "BTC")
    }

    @Test
    fun loadsUntilTheFirstFetchThenShowsTheCache() = statsTest(bot(1), bot(2)) { rig ->
        rig.withBalances()
        val model = rig.model()
        runCurrent()
        assertTrue(model.state.value.isLoading)
        assertTrue(model.state.value.balances.isEmpty())

        model.startAutoSync()
        runCurrent()
        assertFalse(model.state.value.isLoading)
        assertNull(model.state.value.error)
        assertEquals(listOf(150.0), model.state.value.balances.map { it.total })
    }

    @Test
    fun allBotsAddUpPerStakeCurrency() = statsTest(bot(1), bot(2), bot(3)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        val byStake = model.state.value.balances.associate { it.stakeCurrency to it.total }
        assertEquals(mapOf("USDT" to 150.0, "BTC" to 2.0), byStake)
    }

    @Test
    fun oneBotScopeShowsOnlyThatBotAndFocusesOnlyIt() = statsTest(bot(1), bot(2)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.setScope(2)
        model.startAutoSync()
        runCurrent()
        assertEquals(listOf(50.0), model.state.value.balances.map { it.total })
        assertEquals(listOf(2L), rig.fetchesOf(SyncKind.Balance))
    }

    @Test
    fun switchingScopeWhileSyncingRefocusesAndRecomputes() = statsTest(bot(1), bot(2)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.setScope(1)
        model.startAutoSync()
        runCurrent()
        assertEquals(listOf(100.0), model.state.value.balances.map { it.total })

        model.setScope(null)
        runCurrent()
        assertEquals(listOf(150.0), model.state.value.balances.map { it.total })
        model.setScope(2)
        runCurrent()
        assertEquals(listOf(50.0), model.state.value.balances.map { it.total })
    }

    @Test
    fun disabledBotsAreLeftOut() = statsTest(bot(1), bot(2, enabled = false)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(listOf(100.0), model.state.value.balances.map { it.total })
        assertEquals(listOf(1L), rig.fetchesOf(SyncKind.Balance))
    }

    @Test
    fun everyBotFailingWithNothingCachedShowsTheError() = statsTest(bot(1), bot(2)) { rig ->
        rig.withBalances()
        rig.failing += setOf(1L, 2L)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertFalse(model.state.value.isLoading)
        assertEquals("Couldn't reach Bot1", model.state.value.error)
        assertTrue(model.state.value.balances.isEmpty())
    }

    @Test
    fun aFailedFetchKeepsTheLastNumbers() = statsTest(bot(1)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        rig.failing += 1L
        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(2, rig.fetchesOf(SyncKind.Balance).size)
        assertNull(model.state.value.error)
        assertEquals(listOf(100.0), model.state.value.balances.map { it.total })
    }

    @Test
    fun oneBotFailingStillShowsTheOthers() = statsTest(bot(1), bot(2)) { rig ->
        rig.withBalances()
        rig.failing += 1L
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertNull(model.state.value.error)
        assertEquals(listOf(50.0), model.state.value.balances.map { it.total })
    }

    @Test
    fun stopAutoSyncReleasesTheFocus() = statsTest(bot(1)) { rig ->
        rig.withBalances()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        advanceTimeBy(30_500)
        assertEquals(2, rig.fetchesOf(SyncKind.Balance).size)

        model.stopAutoSync()
        advanceTimeBy(120_000)
        assertEquals(2, rig.fetchesOf(SyncKind.Balance).size)

        model.startAutoSync()
        runCurrent()
        advanceTimeBy(30_500)
        assertTrue(rig.fetchesOf(SyncKind.Balance).size > 2)
    }

    @Test
    fun pageShowsACachedValueBeforeAnyFetch() = statsTest(bot(1)) { rig ->
        rig.cache.saveBalance(1, balance(7.0), 0)
        val model = rig.model()
        runCurrent()
        assertEquals(listOf(7.0), model.state.value.balances.map { it.total })
        assertFalse(model.state.value.isLoading)
        assertTrue(rig.fetched.isEmpty())
    }
}
