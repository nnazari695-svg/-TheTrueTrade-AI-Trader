package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.usecase.SetBotKindUseCase
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestRunner
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class BacktestViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val server = Bot(id = 2, name = "tests", apiUrl = "http://t", username = "u", password = "p", kind = BotKind.BACKTEST)
    private val trading = server.copy(id = 1, name = "bot", kind = BotKind.TRADING)
    private val bots = FakeBots(trading, server)
    private val remote = FakeServer(BotKind.BACKTEST)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val backtests = FakeBacktests()

    private val jobs = FakeJobs()
    private val results = BacktestResults(bots, backtests, NoSettings)

    /** Followed in [scope]; without one a run is never asked after. */
    private fun viewModel(scope: CoroutineScope = CoroutineScope(Job().apply { cancel() })) = BacktestViewModel(
        bots, remote, SetBotKindUseCase(bots, noTradeSync(bots)), backtests, results,
        BacktestRunner(bots, jobs, results, MutableAppLifecycle(true), scope),
        CandleDownloader(bots, FakeCandles(), NoSettings, MutableAppLifecycle(true), scope)
    )

    private val BacktestViewModel.shown get() = state.value.servers?.map { it.bot.name to it.check }

    @Test
    fun onlyBacktestServersAreListedAndChecked() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("tests" to ServerCheck.READY), viewModel.shown)
        assertEquals(1, remote.asked)
    }

    private fun run(file: String) = BacktestRun(file, "S", "id", 0, "", null, null, "1h", "")

    @Test
    fun aRunGoingOnIsShownAndListedOnceDone() = runTest(dispatcher) {
        jobs.running = true
        val viewModel = viewModel(backgroundScope)
        runCurrent()
        assertTrue(viewModel.state.value.progress[2] is BacktestProgress.Running)
        backtests.saved = listOf(run("new"))
        jobs.job = BacktestJob.Ended("new", "S", 0.1)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(listOf("new"), viewModel.state.value.servers!!.single().runs?.map { it.filename })
        assertEquals(0.1, viewModel.state.value.profits[2]?.get(BacktestResults.profitKey("new", "S")))
        // Deleted, its card goes with it.
        viewModel.act(BacktestKey(2, "new", "S"))
        viewModel.delete()
        runCurrent()
        assertNull(viewModel.state.value.progress[2])
    }

    @Test
    fun notesAreSavedAndShown() = runTest(dispatcher) {
        backtests.saved = listOf(run("1"))
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.act(BacktestKey(2, "1", "S"))
        backtests.refusal = Exception("refused")
        viewModel.saveNotes("wider stop ")
        advanceUntilIdle()
        assertEquals("Couldn't save the notes. refused", viewModel.state.value.action?.error)
        backtests.refusal = null
        viewModel.saveNotes("wider stop ")
        advanceUntilIdle()
        assertNull(viewModel.state.value.action)
        assertEquals("wider stop", viewModel.state.value.servers!!.single().runs!!.single().notes)
    }

    @Test
    fun deletingTakesTheWholeFileAndSaysSo() = runTest(dispatcher) {
        backtests.saved = listOf(run("1"), run("1").copy(strategy = "Other"), run("2"))
        results.remember(BacktestKey(2, "1", "Other"), 0.5)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.act(BacktestKey(2, "1", "S"))
        assertEquals(listOf("Other"), viewModel.state.value.action?.alsoDeletes)
        viewModel.delete()
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.action?.deleted)
        assertEquals(listOf("2"), viewModel.state.value.servers!!.single().runs?.map { it.filename })
        assertEquals(emptyMap(), viewModel.state.value.profits[2])
    }

    @Test
    fun runsAreTickedInOrderUpToFour() = runTest(dispatcher) {
        backtests.saved = (1..5).map { run("$it") }
        val viewModel = viewModel()
        advanceUntilIdle()
        fun picked() = viewModel.state.value.picked.map { it.filename }
        listOf("3", "1", "2", "5", "4").forEach { viewModel.togglePicked(BacktestKey(2, it, "S")) }
        assertEquals(listOf("3", "1", "2", "5"), picked())
        viewModel.togglePicked(BacktestKey(2, "1", "S"))
        viewModel.togglePicked(BacktestKey(2, "4", "S"))
        assertEquals(listOf("3", "2", "5", "4"), picked())
        viewModel.clearPicked()
        assertEquals(emptyList(), picked())
    }

    @Test
    fun aTickedRunThatIsGoneIsNotComparedAndLeavesRoom() = runTest(dispatcher) {
        backtests.saved = (1..5).map { run("$it") }
        val viewModel = viewModel()
        advanceUntilIdle()
        (1..4).forEach { viewModel.togglePicked(BacktestKey(2, "$it", "S")) }
        backtests.saved = backtests.saved.filter { it.filename != "2" }
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("1", "3", "4"), viewModel.state.value.picked.map { it.filename })
        viewModel.togglePicked(BacktestKey(2, "5", "S"))
        assertEquals(listOf("1", "3", "4", "5"), viewModel.state.value.picked.map { it.filename })
    }

    @Test
    fun aServerThatFailsSaysWhy() = runTest(dispatcher) {
        remote.failure = Exception("refused")
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("tests" to ServerCheck.UNREACHABLE), viewModel.shown)

        remote.failure = BotAuthException("401")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("tests" to ServerCheck.UNAUTHORIZED), viewModel.shown)
    }

    @Test
    fun aServerThatTradesNowIsMovedOnlyWhenAsked() = runTest(dispatcher) {
        remote.kind = BotKind.TRADING
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("tests" to ServerCheck.NOW_TRADING), viewModel.shown)
        assertEquals(BotKind.BACKTEST, bots.getBotById(2)?.kind)

        viewModel.moveToBots(2)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.shown)
        assertEquals(BotKind.TRADING, bots.getBotById(2)?.kind)
    }

    @Test
    fun aNewLoginIsCheckedAgainAndANewNameIsNot() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        bots.updateBot(server.copy(name = "renamed"))
        advanceUntilIdle()
        assertEquals(1, remote.asked)
        bots.updateBot(server.copy(password = "other"))
        advanceUntilIdle()
        assertEquals(2, remote.asked)
        assertEquals(listOf("tests" to ServerCheck.READY), viewModel.shown)
    }

    @Test
    fun aReadyServersRunsAreListedAndKeptWhenTheNextListingFails() = runTest(dispatcher) {
        backtests.saved = listOf(BacktestRun("b.zip", "Two"), BacktestRun("a.zip", "One"), BacktestRun("a.zip", "One"))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("Two", "One"), viewModel.state.value.servers?.single()?.runs?.map { it.strategy })

        backtests.failure = Exception("gone")
        viewModel.refresh()
        advanceUntilIdle()
        val server = viewModel.state.value.servers?.single()
        assertEquals(2, server?.runs?.size)
        assertEquals("Couldn't list the saved backtests.", server?.runsError)
    }

    @Test
    fun aServerWithoutTheListSaysItsTooOld() = runTest(dispatcher) {
        backtests.failure = BotApiException("Not Found", 404)
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals("This FreqTrade is too old to list its saved backtests.", viewModel.state.value.servers?.single()?.runsError)
    }

    @Test
    fun aServerThatDoesntAnswerIsntAskedForItsRuns() = runTest(dispatcher) {
        remote.failure = Exception("refused")
        viewModel()
        advanceUntilIdle()
        assertEquals(0, backtests.listed)
    }

    @Test
    fun theSearchLooksAtStrategyTimeframeAndNotes() {
        val runs = listOf(
            BacktestRun("a", "TrendRider", timeframe = "5m", notes = "wider stop"),
            BacktestRun("b", "TrendRider", timeframe = "1h"),
            BacktestRun("c", "Reversal", timeframe = "5m")
        )
        assertEquals(3, runs.matching(" ").size)
        assertEquals(listOf("a"), runs.matching("trend 5m").map { it.filename })
        assertEquals(listOf("a"), runs.matching("STOP").map { it.filename })
    }

    @Test
    fun aRunsDatesAreUtcAndNameTheYearOnce() {
        val run = BacktestRun("a", "S", fromMs = 1_735_689_600_000L, toMs = 1_751_324_340_000L)
        assertEquals("Jan 1 – Jun 30, 2025", runDates(run))
        assertEquals("Dec 31, 2024 – Jun 30, 2025", runDates(run.copy(fromMs = 1_735_603_200_000L)))
        assertEquals("", runDates(run.copy(toMs = null)))
    }
}
