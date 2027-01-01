package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.StrategyParameter
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class GeneralViewModelTest : StatsTestBase() {

    private fun StatsRig.model() =
        GeneralViewModel(botSource, cache, settings, trades, engine)

    private fun StatsRig.withInfos() {
        generals[1] = BotGeneralInfoSnapshot(
            stakeCurrency = "USDT", profitClosedCoin = 10.0, profitAllCoin = 12.0, tradeCount = 10,
            closedTradeCount = 9, winningTrades = 6, losingTrades = 3, profitClosedRatioMean = 0.02,
            maxDrawdownPct = 0.05, bestPair = "BTC/USDT", bestPairProfit = 5.0, botStartDate = "2026-02-01",
        )
        generals[2] = BotGeneralInfoSnapshot(
            stakeCurrency = "USDT", profitClosedCoin = 20.0, profitAllCoin = 18.0, tradeCount = 30,
            closedTradeCount = 30, winningTrades = 10, losingTrades = 20, profitClosedRatioMean = 0.04,
            maxDrawdownPct = 0.10, bestPair = "ETH/USDT", bestPairProfit = 9.0, botStartDate = "2026-01-01",
        )
    }

    @Test
    fun allBotsAreAggregated() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        val model = rig.model()
        runCurrent()
        assertTrue(model.state.value.isLoading)

        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertFalse(s.isLoading)
        assertEquals(listOf(1L, 2L), s.botInfos.map { it.first.id }.sorted())
        with(s.aggregated) {
            assertEquals(30.0, profitClosedCoin)
            assertEquals(40, tradeCount)
            assertEquals(16.0 / 39.0, winrate, 1e-9)
            // weighted by trade count: (0.02 * 10 + 0.04 * 30) / 40
            assertEquals(0.035, profitClosedRatioMean, 1e-9)
            assertEquals(0.10, maxDrawdownPct)
            assertEquals("2026-01-01", botStartDate)
            assertEquals("ETH/USDT", bestPair)
            assertEquals("USDT", stakeCurrency)
        }
    }

    @Test
    fun oneBotScopeIsNotMixedWithTheOthers() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        val model = rig.model()
        model.setScope(1)
        model.startAutoSync()
        runCurrent()
        val s = model.state.value
        assertEquals(listOf(1L), s.botInfos.map { it.first.id })
        assertEquals(10, s.aggregated.tradeCount)
        assertEquals(listOf(1L), rig.fetchesOf(SyncKind.General))
        assertEquals(listOf(1L), rig.fetchesOf(SyncKind.StrategyParams))
    }

    @Test
    fun switchingScopeRecomputesTheAggregate() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        val model = rig.model()
        model.setScope(2)
        model.startAutoSync()
        runCurrent()
        assertEquals(30, model.state.value.aggregated.tradeCount)

        model.setScope(null)
        runCurrent()
        assertEquals(40, model.state.value.aggregated.tradeCount)
    }

    @Test
    fun everyBotFailingShowsTheErrorAndNoNumbers() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        rig.failing += setOf(1L, 2L)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals("Couldn't reach Bot1", model.state.value.error)
        assertFalse(model.state.value.isLoading)
        assertEquals(0, model.state.value.aggregated.tradeCount)
    }

    @Test
    fun aBotThatFailsAfterAFetchKeepsItsCachedNumbers() = statsTest(bot(1)) { rig ->
        rig.withInfos()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        rig.failing += 1L
        advanceTimeBy(31_000)
        assertNull(model.state.value.error)
        assertEquals(10, model.state.value.aggregated.tradeCount)
    }

    @Test
    fun strategyParametersComeByBotId() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        rig.params[1] = StrategyParameters("StratA", listOf(StrategyParameter("rsi", "buy", "IntParameter", "30")))
        rig.params[2] = StrategyParameters("StratB")
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(setOf(1L, 2L), model.state.value.strategyParams.keys)
        assertEquals("StratA", model.state.value.strategyParams[1]?.strategy)
        assertEquals(1, model.state.value.strategyParams[1]?.params?.size)
    }

    @Test
    fun balancesComeByBotIdForTheBotsInScope() = statsTest(bot(1), bot(2)) { rig ->
        rig.withInfos()
        rig.balances[1] = BalanceInfo(startingCapital = 1000.0)
        rig.balances[2] = BalanceInfo(startingCapital = 500.0)
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(mapOf(1L to 1000.0, 2L to 500.0), model.state.value.balances.mapValues { it.value.startingCapital })

        model.setScope(2)
        runCurrent()
        assertEquals(setOf(2L), model.state.value.balances.keys)

        model.stopAutoSync()
        val fetched = rig.fetchesOf(SyncKind.Balance).size
        advanceTimeBy(3_600_000)
        assertEquals(fetched, rig.fetchesOf(SyncKind.Balance).size)
    }

    @Test
    fun aPeriodIsWorkedOutFromTheCachedTradesOnTheBalanceWhenItStarts() = statsTest(bot(1)) { rig ->
        rig.withInfos()
        rig.balances[1] = BalanceInfo(startingCapital = 1000.0)
        rig.trades.trades.value = listOf(
            closedTrade(1, 1, profitAbs = 30.0, openDate = "2026-09-01 12:00:00", closeDate = "2026-09-02 12:00:00"),
            closedTrade(1, 2, profitAbs = 5.0, openDate = "2026-10-01 12:00:00", closeDate = "2026-10-02 12:00:00"),
            closedTrade(1, 3, profitAbs = -2.0, openDate = "2026-10-03 12:00:00", closeDate = "2026-10-04 12:00:00"),
        )
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        // All: the bot's own /profit.
        assertEquals(10.0, model.state.value.aggregated.profitClosedCoin)
        assertNull(model.state.value.periodFrom)

        val from = tradeTimeMs("2026-10-01 00:00:00")!!
        model.setPeriod(StatsPeriod.Between(from, null))
        runCurrent()
        val s = model.state.value
        assertEquals(3.0, s.aggregated.profitClosedCoin, 1e-9)
        assertEquals(2, s.aggregated.closedTradeCount)
        assertEquals(listOf(2, 3), s.closedTrades.getValue(1).map { it.tradeId })
        assertEquals("2026-10-01 00:00:00", s.periodFrom)
        // Invested vs return is on what the bot had when the period started: 1,000 plus the 30 before.
        assertEquals(1030.0, s.investedBalances.getValue(1).startingCapital, 1e-9)
        assertEquals(1000.0, s.balances.getValue(1).startingCapital, 1e-9)
    }

    @Test
    fun comparingWorksOutTheStretchJustBefore() = statsTest(bot(1)) { rig ->
        rig.withInfos()
        rig.balances[1] = BalanceInfo(startingCapital = 1000.0)
        rig.trades.trades.value = listOf(
            closedTrade(1, 1, profitAbs = 30.0, openDate = "2026-09-01 12:00:00", closeDate = "2026-09-02 12:00:00"),
            closedTrade(1, 2, profitAbs = 8.0, openDate = "2026-09-24 12:00:00", closeDate = "2026-09-25 12:00:00"),
            closedTrade(1, 3, profitAbs = 5.0, openDate = "2026-10-01 12:00:00", closeDate = "2026-10-02 12:00:00"),
        )
        val model = rig.model()
        model.startAutoSync()
        // 1 to 10 October; before it, 21 to 30 September.
        val from = tradeTimeMs("2026-10-01 00:00:00")!!
        model.setPeriod(StatsPeriod.Between(from, from + 10 * 86_400_000L - 1))
        runCurrent()
        assertNull(model.state.value.comparison)

        model.setCompare(true)
        runCurrent()
        val c = model.state.value.comparison!!
        assertEquals(tradeTimeMs("2026-09-21 00:00:00"), c.window.fromMs)
        assertEquals(from - 1, c.window.toMs)
        assertEquals(8.0, c.botInfos.single().second.profitClosedCoin, 1e-9)
        assertEquals(5.0, model.state.value.aggregated.profitClosedCoin, 1e-9)
        // The bot traded before 21 September, so the stretch is covered in full.
        assertNull(c.firstTradeMs)

        model.setPeriod(StatsPeriod.All)
        runCurrent()
        assertNull(model.state.value.comparison)
        assertTrue(model.state.value.compareOn)
    }

    @Test
    fun closedTradesAreGroupedByBot() = statsTest(bot(1), bot(2)) { rig ->
        rig.trades.trades.value = listOf(closedTrade(1, 1), closedTrade(1, 2), closedTrade(2, 1))
        val model = rig.model()
        runCurrent()
        assertEquals(mapOf(1L to 2, 2L to 1), model.state.value.closedTrades.mapValues { it.value.size })
    }

    @Test
    fun directionFilterIsReadFromAndSavedToSettings() = statsTest(bot(1)) { rig ->
        rig.settings.putString(ViewStateKeys.STATS_SUMMARY_DIRECTION, TradeDirection.SHORT.name)
        val model = rig.model()
        assertEquals(TradeDirection.SHORT, model.state.value.directionFilter)

        model.setDirectionFilter(TradeDirection.LONG)
        assertEquals(TradeDirection.LONG, model.state.value.directionFilter)
        assertEquals("LONG", rig.settings.values[ViewStateKeys.STATS_SUMMARY_DIRECTION])
    }

    @Test
    fun stopAutoSyncReleasesBothFocuses() = statsTest(bot(1)) { rig ->
        rig.withInfos()
        val model = rig.model()
        model.startAutoSync()
        runCurrent()
        assertEquals(1, rig.fetchesOf(SyncKind.General).size)
        assertEquals(1, rig.fetchesOf(SyncKind.StrategyParams).size)

        model.stopAutoSync()
        advanceTimeBy(3_600_000)
        assertEquals(1, rig.fetchesOf(SyncKind.General).size)
        assertEquals(1, rig.fetchesOf(SyncKind.StrategyParams).size)
    }
}
