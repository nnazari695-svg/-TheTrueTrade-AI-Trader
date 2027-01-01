package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A download that's running on a server, or how the last one ended. */
sealed interface DownloadProgress {
    /**
     * @property step FreqTrade's own words for it, blank before it says.
     * @property progress 0 to 1, of this pass.
     * @property earlier it's on the second pass, for what comes before the candles there were.
     * @property unreachable the server didn't answer the last few times; it may well be running on.
     */
    data class Running(
        val step: String = "", val progress: Double = 0.0, val earlier: Boolean = false, val unreachable: Boolean = false
    ) : DownloadProgress

    /** @property missing what was asked for and still isn't there; empty for one that wasn't started here. */
    data class Finished(val missing: List<StoredCandles> = emptyList()) : DownloadProgress
    data class Failed(val message: String) : DownloadProgress
}

/**
 * A download as it's kept for the next start of the app: FreqTrade knows only its job.
 *
 * @property id the job of the pass it's on.
 * @property earlier what the second pass asks for; null for none, or once it's asked.
 * @property onSecond it's on the second pass.
 */
@Serializable
private data class AskedDownload(val id: String, val request: CandleRequest, val earlier: CandleRequest? = null, val onSecond: Boolean = false)

/** Another download runs on the server: it does one at a time. */
class DownloadBusyException : Exception("The server is busy with another download.")

/**
 * Has a backtest server download candles, and follows it whatever screen is open, as [BacktestRunner]
 * does its runs.
 *
 * FreqTrade only adds to one end of the candles it has: a download is the newer ones first, then a
 * second pass for the older ones of the pairs that had some. What's left of it is in [settings], so
 * closing the app or reloading the page in between doesn't lose the second.
 */
class CandleDownloader(
    bots: BotLocalDataSource,
    private val remote: CandleDownloadDataSource,
    private val settings: SettingsLocalDataSource,
    lifecycle: AppLifecycle,
    private val scope: CoroutineScope,
    every: Duration = 1.seconds
) {
    private val follower = ServerJobFollower(bots, lifecycle, every)
    private val _downloads = MutableStateFlow<Map<Long, DownloadProgress>>(emptyMap())

    /** Per server, the download that's running, or how the last one ended until it's [dismiss]ed. */
    val downloads: StateFlow<Map<Long, DownloadProgress>> = _downloads.asStateFlow()

    private val lock = Mutex()

    private fun isFollowed(serverId: Long) = _downloads.value[serverId] is DownloadProgress.Running

    /** Starts [request]; throws when the server can't be reached or refuses. */
    suspend fun start(server: Bot, request: CandleRequest) = lock.withLock {
        if (isFollowed(server.id)) throw DownloadBusyException()
        val store = remote.store(server)
        val had = store.stored.filter { it.timeframe in request.timeframes }.map { it.pair.lowercase() }.toSet()
        val earlier = request.copy(pairs = request.pairs.filter { it.lowercase() in had }).takeIf { store.canPrepend && it.pairs.isNotEmpty() }
        // The form can be closed meanwhile: once it's asked, the download is there and has to be followed.
        withContext(NonCancellable) {
            val id = try {
                remote.start(server, request, earlier = false)
            } catch (e: BotApiException) {
                if (!e.isBusy) throw e
                // Someone else's, or this one's if the answer to it got lost: seen, it can be waited for.
                runningOn(server)?.let { follow(server, it) }
                throw DownloadBusyException()
            }
            val asked = AskedDownload(id, request, earlier)
            keep(server.id, asked)
            follow(server, id, asked)
        }
    }

    /** Goes on with the download that was started before the app was closed, or follows one [server] is running that wasn't started here. */
    suspend fun look(server: Bot) = lock.withLock {
        if (isFollowed(server.id)) return@withLock
        val asked = kept(server.id)
        if (asked != null) follow(server, asked.id, asked)
        else runningOn(server)?.let { follow(server, it) }
    }

    private suspend fun runningOn(server: Bot): String? = try {
        remote.running(server)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Forgets how the last one ended. */
    fun dismiss(serverId: Long) = _downloads.update { if (it[serverId] is DownloadProgress.Running) it else it - serverId }

    /** [asked]: null for one that wasn't started here. */
    private fun follow(server: Bot, first: String, asked: AskedDownload? = null) {
        _downloads.update { it + (server.id to DownloadProgress.Running(earlier = asked?.onSecond == true)) }
        scope.launch {
            var id = first
            var next = asked?.earlier
            // Whether the second pass was asked for without an answer: only then is a running one ours.
            var unanswered = false
            val end = follower.untilEnd(server, unreachable = { change(server.id) { it.copy(unreachable = true) } }) { now ->
                when (val job = remote.job(now, id)) {
                    is CandleJob.Running -> {
                        change(server.id) { it.copy(step = job.step, progress = job.progress, unreachable = false) }
                        null
                    }
                    is CandleJob.Failed -> DownloadProgress.Failed(job.message.ifBlank { "FreqTrade didn't say why. Its log does." })
                    CandleJob.Unknown -> DownloadProgress.Failed("The server no longer knows of it. It may have been restarted.")
                    CandleJob.Ended -> {
                        val more = next
                        if (more == null) DownloadProgress.Finished(asked?.let { missing(now, it.request) }.orEmpty())
                        else {
                            try {
                                val lost = if (unanswered) remote.running(now) else null
                                unanswered = true
                                id = lost ?: remote.start(now, more, earlier = true)
                                next = null
                                asked?.let { keep(now.id, it.copy(id = id, earlier = null, onSecond = true)) }
                                change(server.id) { DownloadProgress.Running(earlier = true) }
                                null
                            } catch (e: BotApiException) {
                                unanswered = false
                                // For a moment more after it says it's done, or with someone else's meanwhile.
                                if (e.isBusy) {
                                    change(server.id) { DownloadProgress.Running("Waiting for the server", earlier = true) }
                                    null
                                } else DownloadProgress.Failed("The older candles couldn't be asked for. ${e.message.orEmpty()}".trim())
                            }
                        }
                    }
                }
            }
            if (asked != null) keep(server.id, null)
            _downloads.update { if (end == null) it - server.id else it + (server.id to end) }
        }
    }

    private suspend fun missing(server: Bot, request: CandleRequest): List<StoredCandles> {
        fun StoredCandles.key() = pair.lowercase() to timeframe
        val there = remote.store(server).stored.map { it.key() }.toSet()
        return request.pairs.flatMap { pair -> request.timeframes.map { StoredCandles(pair, it) } }.filter { it.key() !in there }
    }

    private fun keep(serverId: Long, asked: AskedDownload?) =
        settings.putString(ViewStateKeys.candleDownload(serverId), asked?.let { json.encodeToString(AskedDownload.serializer(), it) }.orEmpty())

    private fun kept(serverId: Long): AskedDownload? = try {
        settings.getString(ViewStateKeys.candleDownload(serverId), "").ifBlank { null }?.let { json.decodeFromString(AskedDownload.serializer(), it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    private val BotApiException.isBusy: Boolean get() = "already running" in message.orEmpty()

    private fun change(serverId: Long, to: (DownloadProgress.Running) -> DownloadProgress.Running) = _downloads.update { all ->
        val running = all[serverId] as? DownloadProgress.Running ?: return@update all
        all + (serverId to to(running))
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
