package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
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
class CandleDownloaderTest {

    private val server = Bot(id = 4, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)
    private var saved: Bot? = server
    private val bots = object : BotLocalDataSource {
        override fun observeBots(): Flow<List<Bot>> = flowOf(emptyList())
        override fun observeAllBots(): Flow<List<Bot>> = flowOf(emptyList())
        override suspend fun getBots() = emptyList<Bot>()
        override suspend fun getAllBots() = listOfNotNull(saved)
        override suspend fun getEnabledBots() = emptyList<Bot>()
        override suspend fun getBotById(id: Long) = saved?.takeIf { it.id == id }
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot): Long = error("unused")
        override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
        override suspend fun deleteBot(id: Long) = Unit
        override suspend fun hasBots() = true
        override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
        override suspend fun updateBotName(id: Long, name: String) = Unit
        override suspend fun updateBot(bot: Bot) = Unit
    }

    private class Server : CandleDownloadDataSource {
        var store = CandleStore(listOf(StoredCandles("A/U", "1h"), StoredCandles("C/U", "5m")), canDownload = true, canPrepend = true)
        val asked = mutableListOf<Pair<List<String>, Boolean>>()
        val jobs = mutableMapOf<String, CandleJob>()
        var refusal: Exception? = null
        var running: String? = null
        var lost: Exception? = null
        override suspend fun store(server: Bot) = store
        override suspend fun start(server: Bot, request: CandleRequest, earlier: Boolean): String {
            refusal?.let { throw it }
            asked += request.pairs to earlier
            return "job${asked.size}".also { jobs[it] = CandleJob.Running("Downloading A/U", 0.5) }
        }
        override suspend fun job(server: Bot, id: String): CandleJob {
            lost?.let { throw it }
            return jobs[id] ?: CandleJob.Unknown
        }
        override suspend fun running(server: Bot) = running
    }

    private val remote = Server()
    private val stored = mutableMapOf<String, String>()
    private val settings = object : SettingsLocalDataSource {
        override fun getString(key: String, default: String) = stored[key] ?: default
        override fun putString(key: String, value: String) { stored[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }
    private val request = CandleRequest(listOf("A/U", "B/U", "C/U"), listOf("1h"), "20260101-")
    private fun TestScope.downloader(scope: CoroutineScope = backgroundScope) = CandleDownloader(bots, remote, settings, MutableAppLifecycle(true), scope)

    /** The app's, until it's closed. */
    private fun TestScope.untilClosed() = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]))
    private fun TestScope.seconds(n: Int) { advanceTimeBy(n * 1000L); runCurrent() }
    private val CandleDownloader.now get() = downloads.value[4]

    @Test
    fun aPairWithCandlesGetsTheOlderOnesInASecondPass() = runTest {
        val downloader = downloader()
        downloader.start(server, request)
        seconds(1)
        assertEquals(DownloadProgress.Running("Downloading A/U", 0.5), downloader.now)
        remote.jobs["job1"] = CandleJob.Ended
        seconds(1)
        assertEquals(DownloadProgress.Running(earlier = true), downloader.now)
        // C has only 5m candles: all of its 1h ones came with the first.
        assertEquals(listOf(request.pairs to false, listOf("A/U") to true), remote.asked)
        remote.store = remote.store.copy(stored = remote.store.stored + StoredCandles("C/U", "1h"))
        remote.jobs["job2"] = CandleJob.Ended
        seconds(1)
        // What the exchange doesn't have is only in FreqTrade's log.
        assertEquals(DownloadProgress.Finished(listOf(StoredCandles("B/U", "1h"))), downloader.now)
        downloader.dismiss(4)
        assertNull(downloader.now)
    }

    @Test
    fun anOlderServerHasOnePass() = runTest {
        remote.store = remote.store.copy(canPrepend = false)
        val downloader = downloader()
        downloader.start(server, request)
        remote.jobs["job1"] = CandleJob.Ended
        seconds(1)
        assertTrue(downloader.now is DownloadProgress.Finished)
        assertEquals(1, remote.asked.size)
    }

    @Test
    fun theSecondPassWaitsForTheFirstToLetGoAndIsNeverAskedTwice() = runTest {
        val downloader = downloader()
        downloader.start(server, request)
        remote.jobs["job1"] = CandleJob.Ended
        remote.refusal = BotApiException("Data Download is already running.", 400)
        // Someone else's: it isn't the second pass.
        remote.running = "theirs"
        remote.jobs["theirs"] = CandleJob.Running("Downloading Z/U", 0.1)
        seconds(2)
        assertEquals(DownloadProgress.Running("Waiting for the server", earlier = true), downloader.now)
        // The answer to the next try gets lost, and the job is there.
        remote.running = "lost"
        remote.refusal = Exception("timed out")
        remote.jobs["lost"] = CandleJob.Failed("no more disk")
        seconds(3)
        assertEquals(DownloadProgress.Failed("no more disk"), downloader.now)
        assertEquals(1, remote.asked.size)
    }

    @Test
    fun aRefusalIsThrownAndNothingIsFollowed() = runTest {
        val downloader = downloader()
        remote.refusal = BotApiException("Data Download is already running.", 400)
        assertFailsWith<DownloadBusyException> { downloader.start(server, request) }
        assertNull(downloader.now)
        remote.refusal = null
        downloader.start(server, request)
        assertFailsWith<DownloadBusyException> { downloader.start(server, request) }
    }

    @Test
    fun oneStartedElsewhereIsFollowedAndARestartIsSaid() = runTest {
        val downloader = downloader()
        downloader.look(server)
        assertNull(downloader.now)
        remote.running = "theirs"
        remote.jobs["theirs"] = CandleJob.Running()
        downloader.look(server)
        remote.lost = Exception("timed out")
        seconds(3)
        assertTrue((downloader.now as DownloadProgress.Running).unreachable)
        remote.lost = null
        remote.jobs.clear()
        seconds(6)
        assertTrue(downloader.now is DownloadProgress.Failed)
    }

    @Test
    fun theAppCanBeClosedBetweenThePasses() = runTest {
        val first = untilClosed()
        downloader(first).start(server, request)
        first.cancel()
        // Reloaded, and the first pass ended meanwhile.
        remote.jobs["job1"] = CandleJob.Ended
        val second = untilClosed()
        downloader(second).look(server)
        seconds(1)
        second.cancel()
        assertEquals(listOf(request.pairs to false, listOf("A/U") to true), remote.asked)
        // And once more on the second.
        remote.jobs["job2"] = CandleJob.Ended
        val last = downloader()
        last.look(server)
        assertEquals(DownloadProgress.Running(earlier = true), last.now)
        seconds(1)
        assertEquals(DownloadProgress.Finished(listOf(StoredCandles("B/U", "1h"), StoredCandles("C/U", "1h"))), last.now)
        assertEquals(2, remote.asked.size)
        // Said once.
        val later = downloader()
        later.look(server)
        assertNull(later.now)
    }

    @Test
    fun whatKeepsTheServerBusyIsFollowed() = runTest {
        val downloader = downloader()
        remote.refusal = BotApiException("Data Download is already running.", 400)
        remote.running = "theirs"
        remote.jobs["theirs"] = CandleJob.Running("Downloading Z/U", 0.1)
        assertFailsWith<DownloadBusyException> { downloader.start(server, request) }
        seconds(1)
        assertEquals(DownloadProgress.Running("Downloading Z/U", 0.1), downloader.now)
    }

    @Test
    fun aPairIsFoundWhateverItsCase() = runTest {
        remote.store = remote.store.copy(stored = listOf(StoredCandles("kPEPE/U", "1h")))
        val downloader = downloader()
        downloader.start(server, request.copy(pairs = listOf("KPEPE/U")))
        remote.jobs["job1"] = CandleJob.Ended
        seconds(1)
        remote.jobs["job2"] = CandleJob.Ended
        seconds(1)
        assertEquals(listOf(listOf("KPEPE/U") to false, listOf("KPEPE/U") to true), remote.asked)
        assertEquals(DownloadProgress.Finished(), downloader.now)
    }

    @Test
    fun aDeletedServersDownloadIsForgotten() = runTest {
        val downloader = downloader()
        downloader.start(server, request)
        saved = null
        seconds(1)
        assertNull(downloader.now)
    }
}
