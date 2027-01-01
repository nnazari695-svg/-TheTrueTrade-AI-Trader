package com.codeskraps.freqdroid.feature.dashboard

import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingMode
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingViewModel
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogViewModel
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Stats pages that read only the cached trades: each follows the Stats scope. */
internal class TradeScopedViewModelsTest : StatsTestBase() {

    private fun StatsRig.threeTrades() {
        trades.trades.value = listOf(
            closedTrade(1, 1, profitAbs = 10.0, closeDate = "2026-10-02 12:00:00"),
            closedTrade(2, 1, profitAbs = -4.0, closeDate = "2026-10-03 12:00:00"),
            closedTrade(2, 2, profitAbs = 6.0, closeDate = "2026-10-04 12:00:00"),
        )
    }

    // With no trades cached: loading until every bot in scope has been asked once

    @Test
    fun eachPageLoadsUntilTheFirstClosedTradesFetchEnds() = statsTest(bot(1), bot(2), bot(3, enabled = false)) { rig ->
        rig.failing += 2L
        val cumulative = CumulativeProfitViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        val distribution = ProfitDistributionViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        val timing = TimingViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        val log = TradesLogViewModel(rig.trades, rig.botSource, rig.engine)
        val overTime = ProfitOverTimeViewModel(rig.trades, rig.settings, rig.botSource, rig.cache, rig.engine)
        fun loading() = listOf(
            cumulative.state.value.isLoading, distribution.state.value.isLoading, timing.state.value.isLoading,
            log.state.value.isLoading, overTime.state.value.isLoading,
        )
        runCurrent()
        assertEquals(List(5) { true }, loading())

        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()
        assertEquals(List(5) { true }, loading())
        timing.setScope(1)
        runCurrent()
        assertFalse(timing.state.value.isLoading)
        timing.setScope(null)

        // The other bot can't be reached: empty, not loading for ever.
        rig.engine.refresh(SyncKind.ClosedTrades, 2)
        runCurrent()
        assertEquals(List(5) { false }, loading())
    }

    @Test
    fun cachedTradesShowWithoutWaitingForTheFetch() = statsTest(bot(1), bot(2)) { rig ->
        rig.trades.trades.value = listOf(closedTrade(1, 1))
        val model = TimingViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        runCurrent()
        assertFalse(model.state.value.isLoading)
        assertEquals(1, model.state.value.trades.size)
    }

    // Cumulative profit

    @Test
    fun cumulativeProfitFollowsTheScopeAndAddsOpenProfit() = statsTest(bot(1), bot(2)) { rig ->
        rig.threeTrades()
        rig.trades.trades.value += openTrade(2, 9, profitAbs = 1.5)
        val model = CumulativeProfitViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        assertTrue(model.state.value.isLoading)
        runCurrent()
        // A zero when the first trade opened, then one point per closed trade.
        assertEquals(listOf(0.0, 10.0, 6.0, 12.0), model.state.value.points.map { it.cumProfit })
        assertFalse(model.state.value.isLoading)
        assertEquals(13.5, model.state.value.openProjection)

        model.setScope(2)
        runCurrent()
        assertEquals(listOf(0.0, -4.0, 2.0), model.state.value.points.map { it.cumProfit })
        assertEquals(3.5, model.state.value.openProjection)

        model.setScope(1)
        runCurrent()
        assertEquals(listOf(0.0, 10.0), model.state.value.points.map { it.cumProfit })
        assertNull(model.state.value.openProjection)
    }

    @Test
    fun cumulativeProfitWithNoClosedTradesIsEmpty() = statsTest(bot(1)) { rig ->
        val model = CumulativeProfitViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()
        assertTrue(model.state.value.points.isEmpty())
        assertFalse(model.state.value.isLoading)
    }

    @Test
    fun cumulativeProfitWindowIsClampedAndSavedPerScope() = statsTest(bot(1), bot(2)) { rig ->
        rig.threeTrades()
        val model = CumulativeProfitViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        runCurrent()
        model.setWindow(1, 50)
        assertEquals(1, model.state.value.windowStart)
        assertEquals(3, model.state.value.windowEnd)
    }

    // Profit distribution

    @Test
    fun profitDistributionOnlyBinsTheScopesTrades() = statsTest(bot(1), bot(2)) { rig ->
        rig.threeTrades()
        val model = ProfitDistributionViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        runCurrent()
        // 10 % and 6 % wins on average, one -4 % loss
        assertEquals(8.0, model.state.value.averageWin!!, 1e-9)
        assertEquals(-4.0, model.state.value.averageLoss!!, 1e-9)

        model.setScope(1)
        runCurrent()
        assertEquals(10.0, model.state.value.averageWin!!, 1e-9)
        assertNull(model.state.value.averageLoss)

        model.setScope(2)
        runCurrent()
        assertEquals(6.0, model.state.value.averageWin!!, 1e-9)
        assertEquals(-4.0, model.state.value.averageLoss!!, 1e-9)
    }

    @Test
    fun profitDistributionBinSizeIsValidatedOnRestoreAndSaved() = statsTest(bot(1)) { rig ->
        rig.settings.putString(ViewStateKeys.STATS_DISTRIBUTION_BINS, "7")
        val model = ProfitDistributionViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        assertEquals(10, model.state.value.binSize)

        model.setBinSize(25)
        assertEquals(25, model.state.value.binSize)
        assertEquals("25", rig.settings.values[ViewStateKeys.STATS_DISTRIBUTION_BINS])
    }

    @Test
    fun profitDistributionAbsoluteBinsTheStakeCurrencyAndIsSaved() = statsTest(bot(1)) { rig ->
        // Same % on different stakes: 2 % of 500 and 2 % of 50, and a 5 % loss of 100.
        rig.trades.trades.value = listOf(
            closedTrade(1, 1, profitAbs = 10.0, profitRatio = 0.02),
            closedTrade(1, 2, profitAbs = 1.0, profitRatio = 0.02),
            closedTrade(1, 3, profitAbs = -5.0, profitRatio = -0.05),
        )
        val model = ProfitDistributionViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        runCurrent()
        assertEquals(BucketMode.RELATIVE, model.state.value.mode)
        assertEquals(2.0, model.state.value.averageWin!!, 1e-9)

        model.setMode(BucketMode.ABSOLUTE)
        assertEquals(5.5, model.state.value.averageWin!!, 1e-9)
        assertEquals(-5.0, model.state.value.averageLoss!!, 1e-9)
        // The axis spans the currency amounts, not the 2 % and -5 %.
        assertTrue(model.state.value.bins.first().start <= -5.0)
        assertTrue(model.state.value.bins.last().end >= 10.0)
        assertEquals(3, model.state.value.bins.sumOf { it.count })
        assertEquals("ABSOLUTE", rig.settings.values[ViewStateKeys.STATS_DISTRIBUTION_MODE])

        // Restored, and the trades that arrive later are binned in it too.
        val restored = ProfitDistributionViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        runCurrent()
        assertEquals(BucketMode.ABSOLUTE, restored.state.value.mode)
        assertEquals(5.5, restored.state.value.averageWin!!, 1e-9)
    }

    // Timing

    @Test
    fun timingFollowsTheScopeAndOnlyOffersDirectionWithShorts() = statsTest(bot(1), bot(2)) { rig ->
        rig.trades.trades.value = listOf(
            closedTrade(1, 1),
            closedTrade(2, 1),
            closedTrade(2, 2, isShort = true),
        )
        val model = TimingViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        assertTrue(model.state.value.isLoading)
        runCurrent()
        assertEquals(3, model.state.value.trades.size)
        assertTrue(model.state.value.hasShorts)

        model.setScope(1)
        runCurrent()
        assertEquals(1, model.state.value.trades.size)
        assertFalse(model.state.value.hasShorts)

        // With no shorts in scope a Short filter does nothing.
        model.setDirection(TradeDirection.SHORT)
        runCurrent()
        assertEquals(1, model.state.value.trades.size)

        model.setScope(2)
        runCurrent()
        assertEquals(listOf(true), model.state.value.trades.map { it.isShort })
        model.setDirection(TradeDirection.LONG)
        runCurrent()
        assertEquals(listOf(false), model.state.value.trades.map { it.isShort })
    }

    @Test
    fun timingModeIsSavedAndRestored() = statsTest(bot(1)) { rig ->
        rig.trades.trades.value = listOf(closedTrade(1, 1))
        val model = TimingViewModel(rig.trades, rig.settings, rig.botSource, rig.engine)
        assertEquals(TimingMode.TOTAL, model.state.value.mode)
        model.setMode(TimingMode.AVERAGE)
        runCurrent()
        assertEquals(TimingMode.AVERAGE, model.state.value.mode)
        assertEquals(1, model.state.value.trades.size)
        assertEquals(TimingMode.AVERAGE, TimingViewModel(rig.trades, rig.settings, rig.botSource, rig.engine).state.value.mode)
    }

    // Trades log

    @Test
    fun tradesLogListsTheScopesClosedTradesOldestFirst() = statsTest(bot(1), bot(2)) { rig ->
        rig.threeTrades()
        rig.trades.trades.value += openTrade(1, 7)
        val model = TradesLogViewModel(rig.trades, rig.botSource, rig.engine)
        assertTrue(model.state.value.isLoading)
        runCurrent()
        assertFalse(model.state.value.isLoading)
        assertEquals(listOf("2026-10-02", "2026-10-03", "2026-10-04"), model.state.value.entries.map { it.closeDate })
        assertEquals(0, model.state.value.windowStart)
        assertEquals(2, model.state.value.windowEnd)

        model.setScope(2)
        runCurrent()
        assertEquals(listOf(-4.0, 6.0), model.state.value.entries.map { it.profitPct })
        assertEquals(1, model.state.value.windowEnd)
    }

    @Test
    fun tradesLogOpensOnTheLatestTradesAndKeepsAUserWindow() = statsTest(bot(1)) { rig ->
        rig.trades.trades.value = (1..20).map { closedTrade(1, it, closeDate = "2026-10-${(it + 9)} 12:00:00") }
        val model = TradesLogViewModel(rig.trades, rig.botSource, rig.engine)
        model.setVisibleCount(5)
        runCurrent()
        // Opened on the last 5 of 20 (the first, empty state has nothing to re-lay out yet).
        assertEquals(19, model.state.value.windowEnd)

        model.setVisibleCount(10)
        assertEquals(10, model.state.value.windowStart)

        model.setWindow(2, 6)
        assertEquals(2 to 6, model.state.value.windowStart to model.state.value.windowEnd)
        // A new close comes in: the window the user picked stays.
        rig.trades.trades.value += closedTrade(1, 21, closeDate = "2026-10-30 12:00:00")
        runCurrent()
        assertEquals(2 to 6, model.state.value.windowStart to model.state.value.windowEnd)
        assertNotNull(model.state.value.entries.lastOrNull())
        assertEquals(21, model.state.value.entries.size)
    }
}
