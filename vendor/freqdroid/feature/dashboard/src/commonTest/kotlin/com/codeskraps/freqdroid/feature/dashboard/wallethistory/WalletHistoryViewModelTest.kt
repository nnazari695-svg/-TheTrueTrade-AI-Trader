package com.codeskraps.freqdroid.feature.dashboard.wallethistory

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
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

internal class WalletHistoryViewModelTest : StatsTestBase() {

    private fun StatsRig.model() =
        WalletHistoryViewModel(botSource, cache, settings, engine)

    private fun history(vararg points: Pair<Long, Double>, stake: String = "USDT", unsupported: String? = null) =
        WalletHistory(
            points = points.map { WalletPoint(it.first, it.second) },
            captureStartMs = null,
            stakeCurrency = stake,
            unsupportedReason = unsupported,
        )

    private fun StatsRig.withHistories() {
        wallets[1] = history(1_000L to 100.0, 2_000L to 110.0)
        wallets[2] = history(2_000L to 50.0, 3_000L to 55.0)
    }

    @Test
    fun allBotsGiveOneSeriesEachAndTheUnionOfTimestamps() = statsTest(bot(2, "Two"), bot(1, "One")) { rig ->
        rig.withHistories()
        val model = rig.model()
        runCurrent()
        assertTrue(model.state.value.isLoading)

        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertFalse(s.isLoading)
        assertEquals(listOf("One", "Two"), s.series.map { it.label })   // by bot id
        assertEquals(listOf(1_000L, 2_000L, 3_000L), s.timestamps)
        assertEquals(listOf(100.0, 50.0), s.series.map { it.startingBalance })
        assertEquals("USDT", s.stakeCurrency)
        // The window opens on everything.
        assertEquals(0, s.windowStart)
        assertEquals(2, s.windowEnd)
    }

    @Test
    fun oneBotScopeShowsOnlyItsSeries() = statsTest(bot(1, "One"), bot(2, "Two")) { rig ->
        rig.withHistories()
        val model = rig.model()
        model.setScope(2)
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertEquals(listOf("Two"), s.series.map { it.label })
        assertEquals(listOf(2_000L, 3_000L), s.timestamps)
        assertEquals(listOf(2L), rig.fetchesOf(SyncKind.WalletHistory))

        model.setScope(null)
        runCurrent()
        assertEquals(2, model.state.value.series.size)
    }

    @Test
    fun aBotWithoutAPointDropsOutOfTheSeriesButNotTheScope() = statsTest(bot(1, "One"), bot(2, "Two")) { rig ->
        rig.wallets[1] = history(1_000L to 100.0)
        rig.wallets[2] = history()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(listOf("One"), model.state.value.series.map { it.label })
    }

    @Test
    fun tooOldBotsAreListedWithTheReason() = statsTest(bot(1, "One"), bot(2, "Old")) { rig ->
        rig.wallets[1] = history(1_000L to 100.0)
        rig.wallets[2] = history(unsupported = "Requires FreqTrade 2026.4+")
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertEquals(listOf("Old"), s.unsupportedBots)
        assertEquals("Requires FreqTrade 2026.4+", s.unsupportedReason)
        assertEquals(listOf("One"), s.series.map { it.label })
    }

    @Test
    fun everyBotFailingShowsTheError() = statsTest(bot(1), bot(2)) { rig ->
        rig.withHistories()
        rig.failing += setOf(1L, 2L)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertEquals("Couldn't reach Bot1", s.error)
        assertFalse(s.isLoading)
        assertTrue(s.series.isEmpty())
    }

    @Test
    fun aFailedRefetchKeepsTheChart() = statsTest(bot(1)) { rig ->
        rig.withHistories()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        rig.failing += 1L
        advanceTimeBy(61_000)
        assertEquals(2, rig.fetchesOf(SyncKind.WalletHistory).size)
        assertNull(model.state.value.error)
        assertEquals(1, model.state.value.series.size)
    }

    @Test
    fun setWindowKeepsTheIndicesInRange() = statsTest(bot(1), bot(2)) { rig ->
        rig.withHistories()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        model.setWindow(1, 99)
        assertEquals(1, model.state.value.windowStart)
        assertEquals(2, model.state.value.windowEnd)
        model.setWindow(-5, 1)
        assertEquals(0, model.state.value.windowStart)
        assertEquals(1, model.state.value.windowEnd)
    }

    @Test
    fun aMovedWindowIsSavedForItsScopeOnceItSettles() = statsTest(bot(1), bot(2)) { rig ->
        rig.withHistories()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        model.setWindow(1, 2)
        assertNull(rig.settings.values[ViewStateKeys.statsEquityWindow(null)])
        advanceTimeBy(500)
        assertTrue(rig.settings.values[ViewStateKeys.statsEquityWindow(null)] != null)
        assertNull(rig.settings.values[ViewStateKeys.statsEquityWindow(1)])
    }

    @Test
    fun theLineGoesOnToTheBalanceNow() = statsTest(bot(1, "One"), bot(2, "Two")) { rig ->
        rig.withHistories()
        rig.cache.saveBalance(1, BalanceInfo(total = 90.0, managedTotal = 120.0), 5_000L)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        val (one, two) = s.series
        assertEquals(WalletChartPoint(5_000L, 120.0), one.points.last())
        assertTrue(one.endsLive)
        assertFalse(two.endsLive) // no balance yet
        assertEquals(100.0, one.startingBalance)
        // The selector keeps to what was recorded; a window up to its end shows the balance now.
        assertEquals(listOf(1_000L, 2_000L, 3_000L), s.timestamps)
        assertEquals(5_000L, s.windowEndMs)

        model.setWindow(0, 1)
        assertEquals(2_000L, model.state.value.windowEndMs)

        rig.cache.saveBalance(1, BalanceInfo(managedTotal = 125.0), 6_000L)
        runCurrent()
        assertEquals(WalletChartPoint(6_000L, 125.0), model.state.value.series.first().points.last())
        assertEquals(2_000L, model.state.value.windowEndMs)
    }

    @Test
    fun aBalanceOlderThanTheHistoryIsLeftOut() = statsTest(bot(1)) { rig ->
        rig.withHistories()
        rig.cache.saveBalance(1, BalanceInfo(managedTotal = 120.0), 1_500L)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        val line = model.state.value.series.single()
        assertEquals(listOf(1_000L, 2_000L), line.points.map { it.timestampMs })
        assertFalse(line.endsLive)
    }

    @Test
    fun stopAutoSyncReleasesTheFocus() = statsTest(bot(1)) { rig ->
        rig.withHistories()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        model.stopAutoSync()
        advanceTimeBy(600_000)
        assertEquals(1, rig.fetchesOf(SyncKind.WalletHistory).size)
    }
}
