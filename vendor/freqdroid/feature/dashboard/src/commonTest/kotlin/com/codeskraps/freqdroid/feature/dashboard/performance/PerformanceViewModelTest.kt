package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.ui.StatsBar
import com.codeskraps.freqdroid.feature.common.ui.StatsScale
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.test.Test
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class PerformanceViewModelTest : StatsTestBase() {

    private fun StatsRig.model() =
        PerformanceViewModel(botSource, cache, settings, trades, engine)

    private fun StatsRig.withStats() {
        performances[1] = PerformanceStats(
            performance = listOf(StatsRow("BTC/USDT", profitPct = 2.0, profitAbs = 10.0, count = 1), StatsRow("ETH/USDT", 1.0, 3.0, 3)),
            exits = listOf(StatsRow("roi", 1.0, 4.0, 2)),
        )
        performances[2] = PerformanceStats(
            performance = listOf(StatsRow("BTC/USDT", profitPct = 4.0, profitAbs = 20.0, count = 3)),
            mixTags = listOf(StatsRow("a / b", 0.5, 1.0, 1)),
        )
    }

    @Test
    fun allBotsMergeRowsByLabelWeightedByCountAndSortedByProfit() = statsTest(bot(1), bot(2)) { rig ->
        rig.withStats()
        val model = rig.model()
        runCurrent()
        assertTrue(model.state.value.isLoading)

        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertFalse(s.isLoading)
        assertEquals(listOf("BTC/USDT", "ETH/USDT"), s.stats.performance.map { it.label })
        val btc = s.stats.performance.first()
        assertEquals(30.0, btc.profitAbs)
        assertEquals(4, btc.count)
        // (2.0 * 1 + 4.0 * 3) / 4
        assertEquals(3.5, btc.profitPct, 1e-9)
        assertEquals(listOf("roi"), s.stats.exits.map { it.label })
        assertEquals(listOf("a / b"), s.stats.mixTags.map { it.label })
    }

    @Test
    fun oneBotScopeFiltersStatsAndClosedTrades() = statsTest(bot(1), bot(2)) { rig ->
        rig.withStats()
        rig.trades.trades.value = listOf(closedTrade(1, 1), closedTrade(2, 1), closedTrade(2, 2))
        val model = rig.model()
        runCurrent()
        assertEquals(3, model.state.value.closedTrades.size)

        model.setScope(2)
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertEquals(listOf(20.0), s.stats.performance.map { it.profitAbs })
        assertEquals(listOf(2L, 2L), s.closedTrades.map { it.botId })
        assertEquals(listOf(2L), rig.fetchesOf(SyncKind.Performance))

        model.setScope(null)
        runCurrent()
        assertEquals(3, model.state.value.closedTrades.size)
        assertEquals(30.0, model.state.value.stats.performance.first().profitAbs)
    }

    @Test
    fun oneCurrencyAtATime() = statsTest(bot(1), bot(2)) { rig ->
        rig.performances[1] = PerformanceStats(
            performance = listOf(StatsRow("ETH/BTC", 1.0, 0.5, 2)), entries = listOf(StatsRow("ema", 1.0, 0.5, 2))
        )
        rig.performances[2] = PerformanceStats(
            performance = listOf(StatsRow("BTC/USDT:USDT", 4.0, 20.0, 3)), entries = listOf(StatsRow("ema", 4.0, 20.0, 3))
        )
        rig.trades.trades.value = listOf(closedTrade(1, 1).copy(pair = "ETH/BTC"), closedTrade(2, 1))
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        // The same tag on both bots isn't added up.
        assertEquals(listOf("USDT", "BTC"), model.state.value.currencies)
        assertEquals(listOf(20.0), model.state.value.stats.entries.map { it.profitAbs })
        assertEquals(listOf(2L), model.state.value.shownTrades.map { it.botId })

        model.setCurrency("BTC")
        runCurrent()
        assertEquals(listOf(0.5), model.state.value.stats.entries.map { it.profitAbs })
        assertEquals(listOf(1L), model.state.value.shownTrades.map { it.botId })
    }

    @Test
    fun barsShareAZeroLine() {
        val rows = listOf(StatsRow("a", 1.0, 30.0, 1), StatsRow("b", 0.0, 0.0, 1), StatsRow("c", -1.0, -10.0, 1))
        assertEquals(
            listOf(StatsBar(0.25f, 1f), StatsBar(0.25f, 0.25f), StatsBar(0.25f, 0f)),
            rows.map { StatsScale(rows).barOf(it) }
        )
        // Only profits: from the left edge.
        assertEquals(StatsBar(0f, 1f), StatsScale(rows.take(1)).barOf(rows[0]))
    }

    @Test
    fun everyBotFailingShowsTheError() = statsTest(bot(1)) { rig ->
        rig.withStats()
        rig.failing += 1L
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals("Couldn't reach Bot1", model.state.value.error)
        assertTrue(model.state.value.stats.performance.isEmpty())
    }

    @Test
    fun tabIsRestoredAndSaved() = statsTest(bot(1)) { rig ->
        rig.settings.putString(ViewStateKeys.STATS_PERFORMANCE_TAB, PerformanceTab.EXITS.name)
        val model = rig.model()
        assertEquals(PerformanceTab.EXITS, model.state.value.activeTab)

        model.setTab(PerformanceTab.MIX_TAG)
        assertEquals(PerformanceTab.MIX_TAG, model.state.value.activeTab)
        assertEquals("MIX_TAG", rig.settings.values[ViewStateKeys.STATS_PERFORMANCE_TAB])
    }

    @Test
    fun stopAutoSyncReleasesTheFocus() = statsTest(bot(1)) { rig ->
        rig.withStats()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        advanceTimeBy(15 * 60_000L + 1_000)
        assertEquals(2, rig.fetchesOf(SyncKind.Performance).size)

        model.stopAutoSync()
        advanceTimeBy(3_600_000)
        assertEquals(2, rig.fetchesOf(SyncKind.Performance).size)
    }

    @Test
    fun aBacktestsRowsHaveFiguresWhenAskedFor() = statsTest(bot(1)) { rig ->
        assertFalse(rig.model().state.value.hasFigures)
        val trades = listOf(closedTrade(1, 1), closedTrade(1, 2).copy(pair = "ETH/USDT", exitReason = "roi"))
        rig.trades.trades.value = trades
        fun ofRun() = PerformanceViewModel(
            rig.botSource, rig.cache, rig.settings, rig.trades, rig.engine,
            run = RunTrades(trades, 1000.0, 0L..tradeTimeMs(trades[0].closeDate!!)!! + 1), worker = StandardTestDispatcher(testScheduler)
        )
        val model = ofRun()
        runCurrent()
        assertTrue(model.state.value.hasFigures && model.state.value.figures.isEmpty())
        model.setShowFigures(true)
        runCurrent()
        assertEquals(trades.map { it.pair }.toSet(), model.state.value.figures.keys)
        model.setTab(PerformanceTab.EXITS)
        runCurrent()
        assertEquals(PerformanceTab.EXITS, model.state.value.figuresTab)
        assertTrue("roi" in model.state.value.figures)
        // A period without a day of the run has none; the choice is kept.
        model.setPeriod(StatsPeriod.Between(Long.MAX_VALUE - 1, null))
        runCurrent()
        assertTrue(model.state.value.figures.isEmpty())
        assertTrue(ofRun().state.value.showFigures)
    }
}
