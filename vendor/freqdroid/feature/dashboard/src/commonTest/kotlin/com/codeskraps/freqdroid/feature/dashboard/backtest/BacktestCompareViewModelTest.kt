package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.backtest.StrategyPrint
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class BacktestCompareViewModelTest : StatsTestBase() {

    private fun at(date: String) = tradeTimeMs("$date 00:00:00")!!

    /** Each file covers its own dates; the ones in [failing] can't be had. */
    private inner class Saved : BacktestDataSource {
        val failing = mutableSetOf<String>()
        val asked = mutableListOf<String>()
        val dates = mutableMapOf<String, Pair<String, String>>()

        override suspend fun runs(server: Bot) = listOf(BacktestRun("a", "S", "id", 5, "wider stop", null, null, "1h", ""))
        override suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult {
            asked += filename
            if (filename in failing) error("gone")
            val (from, to) = dates[filename] ?: ("2025-01-01" to "2025-07-01")
            return BacktestResult(
                filename, strategy, BotGeneralInfoSnapshot(strategy = strategy, stakeCurrency = "USDT", profitClosedRatio = 0.5),
                listOf(
                    closedTrade(BACKTEST_BOT_ID, 1, profitAbs = 100.0, closeDate = "2025-02-01 12:00:00", openDate = "2025-01-31 12:00:00"),
                    closedTrade(BACKTEST_BOT_ID, 2, profitAbs = 55.0, closeDate = "2025-05-01 12:00:00", openDate = "2025-04-30 12:00:00"),
                ),
                emptyList(), BalanceInfo(startingCapital = 1000.0), WalletHistory(emptyList(), null, "USDT"),
                BacktestReport(marketChange = 0.2), emptyList(), at(from), at(to)
            )
        }

        override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? = null
        override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) = Unit
        override suspend fun delete(server: Bot, filename: String) = Unit
    }

    /** Per bot or server, its strategy's code; the ones that aren't here can't be asked. */
    private class Jobs : BacktestJobDataSource {
        val codes = mutableMapOf<Long, String>()
        override suspend fun strategy(server: Bot, name: String) = BacktestStrategy(name, code = codes[server.id] ?: error("gone"))
        override suspend fun setup(server: Bot): BacktestSetup = error("unused")
        override suspend fun start(server: Bot, request: BacktestRequest) = error("unused")
        override suspend fun job(server: Bot): BacktestJob = error("unused")
        override suspend fun isRunning(server: Bot) = error("unused")
        override suspend fun stop(server: Bot) = error("unused")
    }

    private val jobs = Jobs()
    private val saved = Saved()
    private val a = BacktestKey(9, "a", "S")
    private val b = BacktestKey(9, "b", "S")
    private val server = bot(9, "lab", enabled = false)

    private fun viewModel(rig: StatsRig) = BacktestCompareViewModel(
        BacktestResults(rig.botSource, saved, rig.settings), saved, rig.botSource, rig.cache, rig.trades, rig.engine, jobs,
        worker = Dispatchers.Main, now = { at("2025-08-01") }
    )

    private fun TestScope.opened(rig: StatsRig, vararg keys: BacktestKey) = viewModel(rig).also {
        it.open(keys.toList())
        runCurrent()
    }

    @Test
    fun backtestsOverTheSameDatesShowAllOfEach() = statsTest(server) { rig ->
        val state = opened(rig, a, b).state.value
        assertNull(state.opening)
        assertNull(state.days)
        assertFalse(state.canChoose)
        assertEquals(listOf(50.0, 50.0), state.columns.map { it.figures!!.info.profitClosedRatio * 100 })
        assertEquals(0.2, state.columns[0].report?.marketChange)
        // Its notes are only in the server's list.
        assertEquals("wider stop", state.columns[0].run?.notes)
        assertNull(state.columns[1].run)
    }

    @Test
    fun differentDatesCompareTheDaysTheyShareOrAllOfEach() = statsTest(server) { rig ->
        saved.dates["b"] = "2025-04-01" to "2025-09-01"
        val viewModel = opened(rig, a, b)
        assertEquals(PeriodWindow(at("2025-04-01"), at("2025-07-01")), viewModel.state.value.days)
        assertTrue(viewModel.state.value.canChoose)
        assertEquals(1100.0, viewModel.state.value.columns[0].figures!!.balance)
        assertNull(viewModel.state.value.columns[0].report)

        viewModel.showEverything(true)
        runCurrent()
        assertNull(viewModel.state.value.days)
        assertTrue(viewModel.state.value.canChoose)
        assertEquals(1000.0, viewModel.state.value.columns[0].figures!!.balance)
    }

    @Test
    fun withNoDaysInCommonEachShowsItsOwn() = statsTest(server) { rig ->
        saved.dates["b"] = "2025-08-01" to "2025-09-01"
        val state = opened(rig, a, b).state.value
        assertTrue(state.nothingShared)
        assertNull(state.days)
        assertFalse(state.canChoose)
        assertTrue(compareNotes(state, listOf("S", "S")).any { "no days in common" in it })
    }

    @Test
    fun linesOnTopOfEachOtherAreSaid() = statsTest(server) { rig ->
        val state = opened(rig, a, b).state.value
        assertTrue(compareNotes(state, listOf("One", "Two")).any { "2 lines are the same (One, Two)" in it })
        val different = state.copy(columns = state.columns.take(1))
        assertFalse(compareNotes(different, listOf("One")).any { "the same" in it })
    }

    @Test
    fun oneThatCantBeHadLeavesTheOthersAndIsAskedAgain() = statsTest(server) { rig ->
        saved.failing += "a"
        val viewModel = opened(rig, a, b)
        assertNotNull(viewModel.state.value.columns[0].error)
        assertNotNull(viewModel.state.value.columns[1].figures)

        saved.failing.clear()
        viewModel.retry()
        runCurrent()
        assertNull(viewModel.state.value.columns[0].error)
        assertNotNull(viewModel.state.value.columns[0].figures)
        assertEquals(listOf("a", "b", "a"), saved.asked)
    }

    @Test
    fun aBotsRealTradesCompareOverTheDaysItWasRunning() = statsTest(server, bot(1, "live")) { rig ->
        rig.generals[1] = BotGeneralInfoSnapshot(strategy = "S", stakeCurrency = "USDT", botStartDate = "2025-04-15 00:00:00", timeframe = "1h")
        rig.balances[1] = BalanceInfo(startingCapital = 500.0)
        val real = listOf(closedTrade(1, 1, profitAbs = 50.0, closeDate = "2025-05-02 12:00:00", openDate = "2025-05-01 12:00:00"))
        rig.closedTrades[1] = real
        val viewModel = opened(rig, a)
        viewModel.startAutoSync()
        viewModel.toggleBot(1)
        runCurrent()
        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()

        val state = viewModel.state.value
        assertEquals(listOf(null, 1L), state.columns.map { it.bot?.id })
        assertEquals(PeriodWindow(at("2025-04-15"), at("2025-07-01")), state.days)
        assertEquals(listOf(5.0, 10.0), state.columns.map { it.figures!!.growth.last().totalQuote })

        viewModel.toggleBot(1)
        runCurrent()
        assertEquals(1, viewModel.state.value.columns.size)
        viewModel.stopAutoSync()
    }

    @Test
    fun aBotGivenIsThereAndItsRunCanBeRunAgain() = statsTest(server, bot(1, "live"), bot(2, "other")) { rig ->
        listOf(1L to "S", 2L to "T").forEach { (id, strategy) ->
            rig.generals[id] = BotGeneralInfoSnapshot(strategy = strategy, stakeCurrency = "USDT", botStartDate = "2025-04-15 00:00:00")
            rig.balances[id] = BalanceInfo(startingCapital = 500.0)
        }
        saved.dates["b"] = "2025-02-01" to "2025-07-20"
        val viewModel = viewModel(rig)
        viewModel.startAutoSync()
        viewModel.open(listOf(a, b), botId = 1)
        runCurrent()
        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()
        assertEquals(setOf(1L), viewModel.state.value.pickedBots)
        // The newest one, from its own first day.
        assertEquals(b to at("2025-02-01"), viewModel.state.value.runAgain!!.first.let { it.key to it.fromMs })
        // Which bot's isn't clear with two, and another strategy's wouldn't be the same again.
        viewModel.toggleBot(2)
        runCurrent()
        assertNull(viewModel.state.value.runAgain)
        viewModel.toggleBot(1)
        runCurrent()
        rig.engine.refresh(SyncKind.ClosedTrades, 2)
        runCurrent()
        assertNull(viewModel.state.value.runAgain)
        viewModel.stopAutoSync()
    }

    @Test
    fun theTradesOfABotAreMatchedWithABacktestOfItsStrategy() = statsTest(server, bot(1, "live"), bot(2, "other")) { rig ->
        listOf(1L to "S", 2L to "T").forEach { (id, strategy) ->
            rig.generals[id] = BotGeneralInfoSnapshot(strategy = strategy, stakeCurrency = "USDT", timeframe = "1h", botStartDate = "2025-01-15 00:00:00")
            rig.balances[id] = BalanceInfo(startingCapital = 500.0)
        }
        // The backtest's first, a minute late, and one it still holds where the backtest has its second.
        val real = closedTrade(1, 1, profitAbs = 90.0, closeDate = "2025-02-01 13:00:00", openDate = "2025-01-31 12:01:00")
        rig.closedTrades[1] = listOf(real)
        rig.openTrades[1] = listOf(real.copy(tradeId = 2, openDate = "2025-04-30 12:01:00", closeDate = null, isOpen = true))
        val viewModel = viewModel(rig)
        viewModel.open(listOf(a), botId = 1)
        runCurrent()
        // What it holds isn't known yet, so nothing is said to be only the backtest's.
        assertEquals(0, viewModel.state.value.matches.size)
        // Nor after a fetch that failed, with the rest there.
        listOf(SyncKind.General, SyncKind.Balance, SyncKind.ClosedTrades).forEach { rig.engine.refresh(it, 1) }
        rig.failing += 1
        rig.engine.refresh(SyncKind.OpenTrades, 1)
        runCurrent()
        assertNotNull(viewModel.state.value.columns[1].figures)
        assertEquals(0, viewModel.state.value.matches.size)
        rig.failing.clear()
        rig.engine.refresh(SyncKind.OpenTrades, 1)
        viewModel.startAutoSync()
        runCurrent()
        val match = viewModel.state.value.matches.single()
        assertEquals(0 to 1, match.run to match.bot)
        assertEquals("2 of 2 trades match", matchTitle(match.trades))
        assertEquals(1, match.trades.endedCount)
        // Another strategy's trades aren't the backtest's.
        viewModel.toggleBot(2)
        runCurrent()
        rig.engine.refresh(SyncKind.ClosedTrades, 2)
        runCurrent()
        assertEquals(3, viewModel.state.value.columns.size)
        assertEquals(1, viewModel.state.value.matches.size)
        viewModel.stopAutoSync()
    }

    @Test
    fun aBotThatCantBeReachedSaysSo() = statsTest(server, bot(1, "live")) { rig ->
        rig.failing += 1
        val viewModel = opened(rig, a)
        viewModel.startAutoSync()
        viewModel.toggleBot(1)
        runCurrent()
        assertNotNull(viewModel.state.value.columns[1].error)
        assertNotNull(viewModel.state.value.columns[0].figures)
        viewModel.stopAutoSync()
    }

    @Test
    fun tradesThatCouldntBeHadArentNoTrades() = statsTest(server, bot(1, "live")) { rig ->
        val general = BotGeneralInfoSnapshot(strategy = "S", botStartDate = "2025-04-15 00:00:00", closedTradeCount = 2)
        rig.cache.saveGeneralInfo(1, general, 0)
        rig.cache.saveBalance(1, BalanceInfo(startingCapital = 500.0), 0)
        // The first page of two trades.
        rig.trades.saveTrades(listOf(closedTrade(1, 1, profitAbs = 50.0)))
        val viewModel = opened(rig, a)
        viewModel.toggleBot(1)
        runCurrent()
        val waiting = viewModel.state.value.columns[1]
        assertNull(waiting.figures)
        assertNull(waiting.error)

        rig.failing += 1
        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()
        assertNull(viewModel.state.value.columns[1].figures)
        assertNotNull(viewModel.state.value.columns[1].error)

        rig.failing.clear()
        rig.closedTrades[1] = listOf(closedTrade(1, 2, profitAbs = 5.0))
        rig.engine.refresh(SyncKind.ClosedTrades, 1)
        runCurrent()
        assertNotNull(viewModel.state.value.columns[1].figures)
    }

    @Test
    fun aDisabledBotLeavesRoomForAnother() = statsTest(server, bot(1), bot(2)) { rig ->
        val viewModel = opened(rig, a, b, BacktestKey(9, "c", "S"))
        viewModel.toggleBot(1)
        runCurrent()
        rig.botSource.bots.value = listOf(server, bot(1, enabled = false), bot(2))
        runCurrent()
        viewModel.toggleBot(2)
        runCurrent()
        assertEquals(setOf(2L), viewModel.state.value.pickedBots)
    }

    @Test
    fun fourAreTheMost() = statsTest(server, bot(1), bot(2), bot(3), bot(4)) { rig ->
        val viewModel = opened(rig, a, b)
        (1L..4L).forEach(viewModel::toggleBot)
        runCurrent()
        assertEquals(setOf(1L, 2L), viewModel.state.value.pickedBots)
        assertTrue(viewModel.state.value.isFull)
    }

    @Test
    fun aRunKeepsTheStrategyItRanAndOthersHaveTodays() = statsTest(server) { rig ->
        jobs.codes[9] = "today"
        BacktestResults(rig.botSource, saved, rig.settings).remember(a, StrategyPrint("S", "then"))
        val columns = opened(rig, a, b).state.value.columns
        assertEquals(listOf("then" to true, "today" to false), columns.map { it.ran!!.print!!.code to it.ran.asItRan })
    }

    @Test
    fun aBotsStrategyIsAskedAgainOnceItAnswers() = statsTest(server, bot(1, "live")) { rig ->
        jobs.codes[9] = "x"
        rig.generals[1] = BotGeneralInfoSnapshot(strategy = "S", botStartDate = "2025-04-15 00:00:00")
        rig.balances[1] = BalanceInfo(startingCapital = 500.0)
        rig.failing += 1
        val viewModel = opened(rig, a)
        viewModel.startAutoSync()
        viewModel.toggleBot(1)
        runCurrent()
        assertNull(viewModel.state.value.columns[1].ran?.print)

        rig.failing.clear()
        jobs.codes[1] = "y"
        rig.engine.refresh(SyncKind.General, 1)
        runCurrent()
        val live = viewModel.state.value.columns[1]
        assertEquals("y" to true, live.ran!!.print!!.code to live.ran.asItRan)

        // Away for a moment, it still runs that.
        rig.failing += 1
        rig.engine.refresh(SyncKind.General, 1)
        runCurrent()
        assertEquals("y", viewModel.state.value.columns[1].ran?.print?.code)
        rig.failing.clear()
        rig.engine.refresh(SyncKind.General, 1)
        runCurrent()

        // Edited and started again on both while the page was away; nothing else the bot says has changed.
        viewModel.stopAutoSync()
        jobs.codes[1] = "z"
        jobs.codes[9] = "z"
        viewModel.startAutoSync()
        runCurrent()
        assertEquals(listOf<String?>("z", "z"), viewModel.state.value.columns.map { it.ran?.print?.code })
        viewModel.stopAutoSync()
    }
}
