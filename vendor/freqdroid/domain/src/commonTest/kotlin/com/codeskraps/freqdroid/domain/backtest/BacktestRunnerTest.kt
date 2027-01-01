package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BacktestRunnerTest {

    private val server = Bot(id = 4, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)
    private var saved: Bot? = server
    private val request = BacktestRequest("S", "20260101-")

    private val bots = object : BotLocalDataSource {
        override fun observeBots(): Flow<List<Bot>> = flowOf(emptyList())
        override suspend fun getBots() = emptyList<Bot>()
        override suspend fun getEnabledBots() = emptyList<Bot>()
        override suspend fun getBotById(id: Long) = saved?.takeIf { it.id == id }
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot) = 0L
        override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
        override suspend fun deleteBot(id: Long) = Unit
        override suspend fun hasBots() = true
        override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
        override suspend fun updateBotName(id: Long, name: String) = Unit
        override suspend fun updateBot(bot: Bot) = Unit
    }

    /** Runs until told otherwise ([job]); [failure] is what every call throws. */
    private class Jobs : BacktestJobDataSource {
        var job: BacktestJob = BacktestJob.Running("backtest", 0.5, 7)
        var failure: Exception? = null
        var running = false
        var asked = 0
        var stops = 0
        override suspend fun setup(server: Bot) = BacktestSetup()
        var code = "old"
        var strategyFailure: Exception? = null
        override suspend fun strategy(server: Bot, name: String) = strategyFailure?.let { throw it } ?: BacktestStrategy(name, code = code)
        var answersAfterMs = 0L
        override suspend fun start(server: Bot, request: BacktestRequest) {
            delay(answersAfterMs)
            failure?.let { throw it }
        }
        override suspend fun job(server: Bot): BacktestJob {
            asked++
            failure?.let { throw it }
            return job
        }
        override suspend fun isRunning(server: Bot): Boolean = failure?.let { throw it } ?: running
        var stopRefusal: Exception? = null
        override suspend fun stop(server: Bot) {
            stops++
            stopRefusal?.let { throw it }
        }
    }

    private object NoBacktests : BacktestDataSource {
        override suspend fun runs(server: Bot) = emptyList<BacktestRun>()
        override suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult = error("unused")
        override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? = null
        override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) = Unit
        override suspend fun delete(server: Bot, filename: String) = Unit
    }

    private class Settings : SettingsLocalDataSource {
        val stored = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = stored[key] ?: default
        override fun putString(key: String, value: String) { stored[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private val jobs = Jobs()
    private val results = BacktestResults(bots, NoBacktests, Settings())
    private val lifecycle = MutableAppLifecycle(initial = true)

    private fun TestScope.runner() = BacktestRunner(bots, jobs, results, lifecycle, backgroundScope)
    private fun TestScope.seconds(n: Int) { advanceTimeBy(n * 1000L); runCurrent() }
    private val BacktestRunner.now get() = runs.value[4]

    @Test
    fun aRunIsFollowedToItsSavedResult() = runTest {
        val runner = runner()
        runner.start(server, request)
        assertEquals(BacktestProgress.Running("S"), runner.now)
        seconds(1)
        assertEquals(BacktestProgress.Running("S", "backtest", 0.5, 7), runner.now)
        jobs.job = BacktestJob.Ended("file", "S", 0.25)
        seconds(1)
        assertEquals(BacktestProgress.Finished("S", BacktestKey(4, "file", "S"), 0.25), runner.now)
        // The list shows what it made without opening it.
        assertEquals(0.25, results.profits.value[4]?.get(BacktestResults.profitKey("file", "S")))
        // Not asked again: the answer now holds the whole result.
        val asked = jobs.asked
        seconds(10)
        assertEquals(asked, jobs.asked)
        runner.dismiss(4)
        assertNull(runner.now)
    }

    @Test
    fun stopIsAskedUntilItTakes() = runTest {
        val runner = runner()
        runner.start(server, request)
        runner.stop(4)
        seconds(3)
        assertEquals(3, jobs.stops)
        assertTrue((runner.now as BacktestProgress.Running).stopping)
        jobs.job = BacktestJob.Failed("Stop requested")
        seconds(1)
        assertEquals(BacktestProgress.Stopped("S"), runner.now)
    }

    @Test
    fun aRefusedStopIsNoLostServer() = runTest {
        val runner = runner()
        jobs.stopRefusal = BotApiException("Bot returned HTTP 500", 500)
        runner.start(server, request)
        runner.stop(4)
        seconds(4)
        assertEquals(BacktestProgress.Running("S", "backtest", 0.5, 7, stopping = true), runner.now)
    }

    @Test
    fun aRunIsFollowedThoughTheFormClosedMeanwhile() = runTest {
        val runner = runner()
        jobs.answersAfterMs = 500
        val form = launch { runner.start(server, request) }
        runCurrent()
        form.cancel()
        seconds(2)
        assertTrue(runner.now is BacktestProgress.Running)
    }

    @Test
    fun aFailureSaysWhy() = runTest {
        val runner = runner()
        runner.start(server, request)
        // Also when it was told to stop meanwhile.
        runner.stop(4)
        jobs.job = BacktestJob.Failed("No data found. Terminating.")
        seconds(1)
        assertEquals(BacktestProgress.Failed("S", "No data found. Terminating."), runner.now)
        // And another can start.
        runner.start(server, request)
        assertTrue(runner.now is BacktestProgress.Running)
    }

    @Test
    fun aServerThatDoesntAnswerIsAskedAgain() = runTest {
        val runner = runner()
        runner.start(server, request)
        jobs.failure = Exception("timed out")
        seconds(2)
        assertEquals(false, (runner.now as BacktestProgress.Running).unreachable)
        seconds(1)
        assertTrue((runner.now as BacktestProgress.Running).unreachable)
        jobs.failure = null
        seconds(6)
        assertEquals(BacktestProgress.Running("S", "backtest", 0.5, 7), runner.now)
    }

    @Test
    fun theBotItWasForIsKeptUnlessAnotherRunEnded() = runTest {
        for ((name, bot) in listOf("S" to 1L, "Other" to null)) {
            jobs.job = BacktestJob.Running()
            val runner = runner()
            runner.start(server, request, botId = 1)
            seconds(1)
            assertEquals(1L, (runner.now as BacktestProgress.Running).botId)
            jobs.job = BacktestJob.Ended("file", name, 0.25)
            seconds(1)
            assertEquals(bot, (runner.now as BacktestProgress.Finished).botId)
        }
    }

    @Test
    fun aRefusalIsThrownAndNothingIsFollowed() = runTest {
        val runner = runner()
        jobs.failure = BotApiException("Bot Background task already running", 502)
        assertFailsWith<BacktestServerBusyException> { runner.start(server, request) }
        assertNull(runner.now)
        jobs.failure = null
        runner.start(server, request)
        assertFailsWith<BacktestServerBusyException> { runner.start(server, request) }
    }

    @Test
    fun oneStartedElsewhereIsFound() = runTest {
        val runner = runner()
        runner.look(server)
        assertNull(runner.now)
        jobs.running = true
        runner.look(server)
        runner.look(server)
        jobs.job = BacktestJob.Ended("file", "Other", null)
        seconds(1)
        assertEquals(1, jobs.asked)
        assertEquals(BacktestProgress.Finished("Other", BacktestKey(4, "file", "Other"), null), runner.now)
    }

    @Test
    fun itsNotAskedInTheBackgroundNorOnceTheServerIsGone() = runTest {
        val runner = runner()
        runner.start(server, request)
        lifecycle.setForeground(false)
        seconds(30)
        assertEquals(0, jobs.asked)
        saved = null
        lifecycle.setForeground(true)
        seconds(1)
        assertEquals(0, jobs.asked)
        assertNull(runner.now)
        // Nor once it trades.
        saved = server.copy(kind = BotKind.TRADING)
        runner.start(server, request)
        seconds(1)
        assertNull(runner.now)
    }

    @Test
    fun whatItRanWithIsKeptThoughTheFileChanges() = runTest {
        val runner = runner()
        runner.start(server, request)
        runCurrent()
        jobs.code = "new"
        jobs.job = BacktestJob.Ended("file", "S", 0.25)
        seconds(1)
        val key = BacktestKey(4, "file", "S")
        assertEquals("old", results.printOf(key)?.code)
        results.forget(4, "file")
        assertNull(results.printOf(key))
    }

    @Test
    fun anUnknownStrategyIsNotKeptAndStopsNothing() = runTest {
        val runner = runner()
        jobs.strategyFailure = Exception("can't load")
        runner.start(server, request)
        jobs.job = BacktestJob.Ended("file", "S", 0.25)
        seconds(1)
        assertTrue(runner.now is BacktestProgress.Finished)
        assertNull(results.printOf(BacktestKey(4, "file", "S")))
    }

    @Test
    fun anothersRunDoesntGetThisOnesStrategy() = runTest {
        val runner = runner()
        runner.start(server, request)
        jobs.job = BacktestJob.Ended("file", "Other", 0.25)
        seconds(1)
        assertNull(results.printOf(BacktestKey(4, "file", "Other")))
    }
}
