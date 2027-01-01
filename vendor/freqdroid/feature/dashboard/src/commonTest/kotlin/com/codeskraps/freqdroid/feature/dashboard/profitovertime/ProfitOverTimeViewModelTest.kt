package com.codeskraps.freqdroid.feature.dashboard.profitovertime

import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

internal class ProfitOverTimeViewModelTest : StatsTestBase() {

    private fun StatsRig.model() =
        ProfitOverTimeViewModel(trades, settings, botSource, cache, engine)

    /** Closed just now, so it lands in the newest bucket whatever today is. */
    private val today get() = Clock.System.now().toString().take(10) + " 12:00:00"

    private fun StatsRig.withTrades() {
        trades.trades.value = listOf(
            closedTrade(1, 1, profitAbs = 10.0, closeDate = today),
            closedTrade(2, 1, profitAbs = 5.0, closeDate = today),
            closedTrade(2, 2, profitAbs = -2.0, closeDate = today),
        )
    }

    @Test
    fun allBotsLandInTheSameBucket() = statsTest(bot(1), bot(2)) { rig ->
        rig.withTrades()
        val model = rig.model()
        assertTrue(model.state.value.isLoading)
        runCurrent()
        val s = model.state.value
        assertFalse(s.isLoading)
        assertEquals(13.0, s.buckets.last().profitAbs)
        assertEquals(3, s.buckets.last().tradeCount)
    }

    @Test
    fun oneBotScopeOnlyCountsItsTrades() = statsTest(bot(1), bot(2)) { rig ->
        rig.withTrades()
        val model = rig.model()
        model.setScope(2)
        runCurrent()
        assertEquals(3.0, model.state.value.buckets.last().profitAbs)
        model.setScope(1)
        runCurrent()
        assertEquals(10.0, model.state.value.buckets.last().profitAbs)
        model.setScope(null)
        runCurrent()
        assertEquals(13.0, model.state.value.buckets.last().profitAbs)
    }

    @Test
    fun percentagesNeedEveryBotInScopeToHaveItsBalance() = statsTest(bot(1), bot(2)) { rig ->
        rig.withTrades()
        rig.stakes[1] = TotalStake(1_000.0)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        // Bot 2's balance hasn't come: no percentages for all bots.
        assertNull(model.state.value.buckets.last().profitPct)

        rig.stakes[2] = TotalStake(500.0)
        rig.cache.saveTotalStake(2, TotalStake(500.0), 0)
        runCurrent()
        assertNotNull(model.state.value.buckets.last().profitPct)
    }

    @Test
    fun aBotThatSendsNoBalanceKeepsPercentagesOff() = statsTest(bot(1)) { rig ->
        rig.withTrades()
        rig.stakes[1] = TotalStake(null)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertNull(model.state.value.buckets.last().profitPct)
    }

    @Test
    fun oneBotScopeNeedsOnlyItsOwnBalance() = statsTest(bot(1), bot(2)) { rig ->
        rig.withTrades()
        rig.stakes[1] = TotalStake(1_000.0)
        val model = rig.model()
        model.setScope(1)
        model.startAutoSync()
        runCurrent()
        assertEquals(listOf(1L), rig.fetchesOf(SyncKind.TotalStake))
        assertNotNull(model.state.value.buckets.last().profitPct)
    }

    @Test
    fun aFailingBalanceFetchStillShowsAbsoluteProfit() = statsTest(bot(1)) { rig ->
        rig.withTrades()
        rig.failing += 1L
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(13.0, model.state.value.buckets.last().profitAbs)
        assertNull(model.state.value.buckets.last().profitPct)
    }

    @Test
    fun periodAndModeAreRestoredSavedAndRebucketed() = statsTest(bot(1)) { rig ->
        rig.settings.putString(ViewStateKeys.STATS_PROFIT_PERIOD, BucketPeriod.WEEK.name)
        rig.settings.putString(ViewStateKeys.STATS_PROFIT_MODE, BucketMode.RELATIVE.name)
        rig.withTrades()
        val model = rig.model()
        runCurrent()
        assertEquals(BucketPeriod.WEEK, model.state.value.period)
        assertEquals(BucketMode.RELATIVE, model.state.value.mode)

        val weekly = model.state.value.buckets.map { it.label }
        model.setPeriod(BucketPeriod.DAY)
        assertEquals(BucketPeriod.DAY, model.state.value.period)
        assertEquals("DAY", rig.settings.values[ViewStateKeys.STATS_PROFIT_PERIOD])
        assertTrue(model.state.value.buckets.map { it.label } != weekly)
        assertEquals(13.0, model.state.value.buckets.last().profitAbs)

        model.setMode(BucketMode.ABSOLUTE)
        assertEquals(BucketMode.ABSOLUTE, model.state.value.mode)
        assertEquals("ABSOLUTE", rig.settings.values[ViewStateKeys.STATS_PROFIT_MODE])
    }

    @Test
    fun stopAutoSyncReleasesTheBalanceFocus() = statsTest(bot(1)) { rig ->
        rig.stakes[1] = TotalStake(1_000.0)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        model.stopAutoSync()
        advanceTimeBy(3_600_000)
        assertEquals(1, rig.fetchesOf(SyncKind.TotalStake).size)
    }
}
