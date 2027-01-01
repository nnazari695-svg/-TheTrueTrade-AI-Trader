package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.backtest.BacktestRunner
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.datasource.InMemoryBotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BacktestNewViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val server = Bot(id = 2, name = "tests", apiUrl = "http://t", username = "u", password = "p", kind = BotKind.BACKTEST)
    private val trading = server.copy(id = 1, name = "bot", kind = BotKind.TRADING)
    private val slow = server.copy(id = 3, name = "slow", apiUrl = "http://slow")
    private val bots = FakeBots(trading, server, slow)
    private val jobs = FakeJobs()
    private val candles = FakeCandles()
    private lateinit var downloader: CandleDownloader
    private val cache = InMemoryBotStatsCacheLocalDataSource()
    private val stored = mutableMapOf<String, String>()
    private val settings = object : SettingsLocalDataSource {
        override fun getString(key: String, default: String) = stored[key] ?: default
        override fun putString(key: String, value: String) { stored[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.opened(refresh: suspend (Long) -> Unit = {}): BacktestNewViewModel {
        val runner = BacktestRunner(bots, jobs, BacktestResults(bots, FakeBacktests(), settings), MutableAppLifecycle(true), backgroundScope)
        downloader = CandleDownloader(bots, candles, settings, MutableAppLifecycle(true), backgroundScope)
        return BacktestNewViewModel(bots, jobs, runner, downloader, cache, settings, refresh, now = { 0L }).also {
            it.open(2)
            runCurrent()
        }
    }

    @Test
    fun aRunStartsAndEndsInItsResult() = runTest(dispatcher) {
        val viewModel = opened()
        assertFalse(viewModel.state.value.canStart)
        viewModel.edit { it.copy(strategy = "S", range = DateRange.ALL) }
        runCurrent()
        assertEquals("5m", viewModel.state.value.strategy?.timeframe)
        viewModel.start()
        runCurrent()
        assertEquals("S", jobs.started.single().strategy)
        assertTrue(viewModel.state.value.progress is BacktestProgress.Running)
        // One at a time.
        viewModel.start()
        runCurrent()
        assertEquals(1, jobs.started.size)
        jobs.job = BacktestJob.Ended("file", "S", 0.1)
        advanceTimeBy(1_001)
        assertEquals(BacktestKey(2, "file", "S"), (viewModel.state.value.progress as BacktestProgress.Finished).key)
    }

    @Test
    fun theFormComesBackAsItWasLastRun() = runTest(dispatcher) {
        opened().apply {
            edit { it.copy(strategy = "S", stake = "50") }
            runCurrent()
            start()
            runCurrent()
        }
        assertEquals("50", opened().state.value.form.stake)
        stored.keys.toList().forEach { stored[it] = "not a form" }
        assertEquals(BacktestForm(), opened().state.value.form)
    }

    @Test
    fun aRefusalIsShownUntilTheFormChanges() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.edit { it.copy(strategy = "S") }
        runCurrent()
        jobs.refusal = Exception("refused")
        viewModel.start()
        runCurrent()
        assertEquals("refused", viewModel.state.value.startError)
        assertNull(viewModel.state.value.progress)
        viewModel.edit { it.copy(stake = "1") }
        assertNull(viewModel.state.value.startError)
    }

    @Test
    fun anotherStrategyDropsTheParametersOfTheLast() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.edit { it.copy(strategy = "S") }
        viewModel.edit { it.copy(parameters = mapOf("fast" to "3")) }
        viewModel.edit { it.copy(strategy = "Broken") }
        runCurrent()
        assertTrue(viewModel.state.value.form.parameters.isEmpty())
        // It can't be loaded, which is said but doesn't forbid trying.
        assertNotNull(viewModel.state.value.strategyError)
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun aSlowServersAnswerStaysOutOfAnothersForm() = runTest(dispatcher) {
        jobs.setupMs[3] = 5_000
        val viewModel = opened()
        viewModel.open(3)
        advanceTimeBy(1_000)
        viewModel.open(2)
        advanceTimeBy(10_000)
        assertEquals(2, viewModel.state.value.server?.id)
        assertNotNull(viewModel.state.value.setup)
    }

    @Test
    fun startWaitsForTheStrategyWhoseParametersChanged() = runTest(dispatcher) {
        stored["view_backtest_form_2"] = """{"strategy":"S","parameters":{"fast":"5"}}"""
        jobs.strategyMs = 3_000
        val viewModel = opened()
        viewModel.start()
        runCurrent()
        assertTrue(viewModel.state.value.starting && jobs.started.isEmpty())
        advanceTimeBy(3_001)
        assertEquals("5", jobs.started.single().parameters.single().value.json)
        // Known by now, a wrong one stops it.
        jobs.started.clear()
        stored["view_backtest_form_2"] = """{"strategy":"S","parameters":{"fast":"x"}}"""
        val wrong = opened()
        wrong.start()
        advanceTimeBy(3_001)
        assertTrue(jobs.started.isEmpty() && !wrong.state.value.starting)
    }

    @Test
    fun aBotThatCantFillItInSaysSo() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.fillFrom(trading)
        runCurrent()
        assertNotNull(viewModel.state.value.fillNote)
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", stakeAmount = "0.001", stakeCurrency = "BTC", maxOpenTrades = 3), 0)
        cache.saveBalance(1, BalanceInfo(startingCapital = 0.05), 0)
        viewModel.fillFrom(trading)
        runCurrent()
        val form = viewModel.state.value.form
        assertEquals(listOf("S", "", "", "3"), listOf(form.strategy, form.stake, form.balance, form.maxOpen))
        assertTrue("BTC" in viewModel.state.value.fillNote.orEmpty())
    }

    @Test
    fun aBotFillsInWhatItTradesWith() = runTest(dispatcher) {
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", timeframe = "1h", stakeAmount = "unlimited", maxOpenTrades = -1), 0)
        cache.saveBalance(1, BalanceInfo(startingCapital = 1000.0), 0)
        val viewModel = opened()
        assertEquals(listOf("bot"), viewModel.state.value.bots.map { it.name })
        viewModel.fillFrom(trading)
        runCurrent()
        val form = viewModel.state.value.form
        assertEquals(listOf("S", "1h", "unlimited", "-1", "1000"), listOf(form.strategy, form.timeframe, form.stake, form.maxOpen, form.balance))
        assertTrue(viewModel.state.value.problems.none)
    }

    @Test
    fun aDownloadsTimeframesCanBePickedAndTheFormStays() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.edit { it.copy(strategy = "S", stake = "50") }
        runCurrent()
        jobs.timeframes = listOf("1m", "5m", "1h")
        downloader.start(server, CandleRequest(listOf("A/U"), listOf("1m"), "20260101-"))
        candles.job = CandleJob.Ended
        advanceTimeBy(1_001)
        assertEquals(listOf("1m", "5m", "1h"), viewModel.state.value.setup?.timeframes)
        assertEquals("50", viewModel.state.value.form.stake)
        assertNotNull(viewModel.state.value.strategy)
        // What came before one failed is there too.
        jobs.timeframes = listOf("1m", "5m", "1h", "4h")
        candles.job = CandleJob.Failed("disk full")
        downloader.start(server, CandleRequest(listOf("A/U"), listOf("4h"), "20260101-"))
        advanceTimeBy(1_001)
        assertEquals(listOf("1m", "5m", "1h", "4h"), viewModel.state.value.setup?.timeframes)
    }

    private fun BacktestNewState.match() = filledFrom?.match(form, setup!!, strategy)

    private suspend fun TestScope.filledIn(): BacktestNewViewModel {
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", timeframe = "1h"), 0)
        return opened().also {
            it.fillFrom(trading)
            runCurrent()
        }
    }

    @Test
    fun theBotsStrategyIsComparedWithTheServers() = runTest(dispatcher) {
        assertTrue(filledIn().state.value.match()!!.isSame)
        jobs.versions[1] = "edited" to "8"
        assertEquals(false, filledIn().state.value.match()!!.sameCode)
    }

    @Test
    fun theBotsParametersCanBeUsed() = runTest(dispatcher) {
        jobs.versions[1] = "x" to "12"
        val viewModel = filledIn()
        assertEquals(listOf("fast"), viewModel.state.value.match()!!.parameters!!.map { it.name })
        viewModel.useBotsParameters()
        runCurrent()
        assertTrue(viewModel.state.value.match()!!.isSame)
        viewModel.start()
        runCurrent()
        assertEquals("12", jobs.started.single().parameters.single().value.json)
        // Typed over, it isn't the bot's any more; back to the strategy's own is one of those too.
        viewModel.edit { it.copy(parameters = mapOf("fast" to "3")) }
        assertFalse(viewModel.state.value.match()!!.isSame)
    }

    @Test
    fun aChangeTheBotDoesntHaveIsTakenBack() = runTest(dispatcher) {
        val viewModel = filledIn()
        viewModel.edit { it.copy(parameters = mapOf("fast" to "3")) }
        assertFalse(viewModel.state.value.match()!!.isSame)
        viewModel.useBotsParameters()
        assertTrue(viewModel.state.value.form.parameters.isEmpty())
    }

    @Test
    fun anOldServerCantTakeTheBotsParameters() = runTest(dispatcher) {
        jobs.takesParameters = false
        jobs.versions[1] = "x" to "12"
        val state = filledIn().state.value
        assertEquals(1, state.match()!!.parameters!!.size)
        assertNull(state.form.withParametersOf(state.filledFrom!!, state.setup!!, state.strategy))
    }

    @Test
    fun aBotThatDoesntAnswerIsAskedAgain() = runTest(dispatcher) {
        jobs.silent += 1
        val viewModel = filledIn()
        assertNotNull(viewModel.state.value.filledFrom?.error)
        assertNull(viewModel.state.value.match())
        jobs.silent.clear()
        viewModel.checkBot()
        runCurrent()
        assertNull(viewModel.state.value.filledFrom?.error)
        assertTrue(viewModel.state.value.match()!!.isSame)
    }

    @Test
    fun anotherStrategyOrServerEndsTheCheck() = runTest(dispatcher) {
        jobs.strategyMs = 1_000
        val viewModel = filledIn()
        viewModel.edit { it.copy(strategy = "Broken") }
        advanceTimeBy(5_000)
        assertNull(viewModel.state.value.filledFrom)
        viewModel.fillFrom(trading)
        runCurrent()
        viewModel.open(3)
        advanceTimeBy(5_000)
        assertNull(viewModel.state.value.filledFrom)
    }

    /** Opened to backtest the bot, which started at noon on 2 January 1970. */
    private suspend fun TestScope.openedForBot(sinceMs: Long? = null, botId: Long = 1): BacktestNewViewModel {
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", timeframe = "1h", botStartDate = "1970-01-02 12:00:00"), 0)
        return opened().also {
            it.open(2, botId, sinceMs)
            runCurrent()
        }
    }

    @Test
    fun aBotsBacktestStartsWithItAndHasItsParameters() = runTest(dispatcher) {
        jobs.versions[1] = "x" to "12"
        val viewModel = openedForBot()
        val form = viewModel.state.value.form
        assertEquals(Triple(DateRange.DATES, DAY, null), Triple(form.range, form.fromMs, form.toMs))
        assertEquals(mapOf("fast" to "12"), form.parameters)
        viewModel.start()
        runCurrent()
        assertEquals("19700102-", jobs.started.single().timerange)
        jobs.job = BacktestJob.Ended("file", "S", 0.1)
        advanceTimeBy(1_001)
        assertEquals(1, (viewModel.state.value.progress as BacktestProgress.Finished).botId)
        // Coming back to the screen doesn't fill it in again.
        viewModel.edit { it.copy(stake = "7") }
        viewModel.open(2, 1)
        runCurrent()
        assertEquals("7", viewModel.state.value.form.stake)
    }

    @Test
    fun theDayPickedForABotIsKept() = runTest(dispatcher) {
        openedForBot().apply {
            edit { it.copy(fromMs = 5 * DAY) }
            start()
            runCurrent()
        }
        val again = openedForBot().state.value
        assertEquals(5 * DAY, again.form.fromMs)
        assertNotNull(again.fillNote)
        // Asked for a day, it's that one.
        assertEquals(3 * DAY, openedForBot(sinceMs = 3 * DAY + 5).state.value.form.fromMs)
    }

    @Test
    fun startWaitsForTheBotsParameters() = runTest(dispatcher) {
        jobs.versions[1] = "x" to "12"
        jobs.strategyMs = 3_000
        val viewModel = openedForBot()
        viewModel.start()
        advanceTimeBy(10_000)
        assertEquals("12", jobs.started.single().parameters.single().value.json)
        // The form's own request, cut short by the one for the bot, isn't a failure.
        assertNull(viewModel.state.value.strategyError)
        assertNull(viewModel.state.value.loadError)
    }

    @Test
    fun aBotThatDoesntSayItsParametersIsSaidAndAskedAgain() = runTest(dispatcher) {
        jobs.versions[1] = "x" to "12"
        jobs.silent += 1
        val viewModel = openedForBot()
        assertTrue(viewModel.state.value.filledFrom!!.let { it.error != null && it.takeParameters })
        jobs.silent.clear()
        viewModel.checkBot()
        runCurrent()
        assertEquals(mapOf("fast" to "12"), viewModel.state.value.form.parameters)
    }

    @Test
    fun startWaitsForTheBotsSetupFromTheBeginning() = runTest(dispatcher) {
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", timeframe = "1h", botStartDate = "1970-01-02 12:00:00"), 0)
        val viewModel = opened()
        viewModel.open(2, 1)
        assertTrue(viewModel.state.value.asksBot)
        runCurrent()
        assertFalse(viewModel.state.value.asksBot)
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun aBotRunsWithItsProtectionsAndNothingTriedBefore() = runTest(dispatcher) {
        opened().apply {
            edit { it.copy(strategy = "S") }
            runCurrent()
            edit { it.copy(parameters = mapOf("fast" to "3")) }
            start()
            runCurrent()
        }
        jobs.silent += 1
        val form = openedForBot().state.value.form
        assertTrue(form.protections)
        assertEquals(emptyMap(), form.parameters)
    }

    @Test
    fun theDayARunIsRepeatedFromIsntThePickedOne() = runTest(dispatcher) {
        openedForBot(sinceMs = 5 * DAY).start()
        runCurrent()
        assertEquals(1, jobs.started.size)
        assertEquals(DAY, openedForBot().state.value.form.fromMs)
    }

    @Test
    fun parametersThatDontComeStopTheStartOnce() = runTest(dispatcher) {
        for (failing in listOf(1L, 2L)) {
            jobs.started.clear()
            jobs.silent.clear()
            jobs.strategyMs = 3_000
            val viewModel = openedForBot()
            viewModel.start()
            jobs.silent += failing
            advanceTimeBy(10_000)
            assertEquals(0, jobs.started.size)
            assertNotNull(viewModel.state.value.startError)
            assertTrue(viewModel.state.value.filledFrom!!.takeParameters)
            viewModel.start()
            runCurrent()
            assertEquals(1, jobs.started.size)
        }
    }

    @Test
    fun aBotPickedMeanwhileStays() = runTest(dispatcher) {
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S", stakeAmount = "1"), 0)
        cache.saveGeneralInfo(4, BotGeneralInfoSnapshot(strategy = "S", stakeAmount = "4"), 0)
        val viewModel = opened { if (it == 1L) delay(60_000) }
        viewModel.open(2, 1)
        runCurrent()
        viewModel.fillFrom(trading.copy(id = 4))
        advanceTimeBy(20_000)
        assertEquals("4", viewModel.state.value.form.stake)
        assertFalse(viewModel.state.value.asksBot)
    }

    @Test
    fun aBotThatsGoneOrWithoutAStartIsSaid() = runTest(dispatcher) {
        assertNotNull(openedForBot(botId = 99).state.value.fillNote)
        cache.saveGeneralInfo(1, BotGeneralInfoSnapshot(strategy = "S"), 0)
        val viewModel = opened()
        viewModel.open(2, 1)
        runCurrent()
        assertEquals(DateRange.QUARTER, viewModel.state.value.form.range)
        assertNotNull(viewModel.state.value.fillNote)
    }

    @Test
    fun theBotsPairsWithoutCandlesAreKnown() = runTest(dispatcher) {
        cache.savePairlist(1, PairlistInfo(whitelist = listOf("A/U", "B/U")), 0)
        val state = filledIn().state.value
        assertEquals(listOf("B/U"), state.filledFrom!!.pairsWithoutCandles(state.form, state.setup!!, state.strategy))
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
