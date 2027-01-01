package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A backtest that's running on a server, or how the last one ended. */
sealed interface BacktestProgress {
    /** Blank for one that wasn't started here. */
    val strategy: String

    /**
     * @property step FreqTrade's own name for it, blank before it says.
     * @property progress of [step], 0 to 1.
     * @property stopping it was asked to stop, and hasn't yet.
     * @property unreachable the server didn't answer the last few times; it may well be running on.
     * @property botId the bot whose setup it runs, to compare it with.
     */
    data class Running(
        override val strategy: String,
        val step: String = "",
        val progress: Double = 0.0,
        val trades: Int = 0,
        val stopping: Boolean = false,
        val unreachable: Boolean = false,
        val botId: Long? = null
    ) : BacktestProgress

    /**
     * @property key what it was saved as; null when the server doesn't save backtests.
     * @property botId as [Running.botId].
     */
    data class Finished(override val strategy: String, val key: BacktestKey?, val profit: Double?, val botId: Long? = null) : BacktestProgress
    data class Failed(override val strategy: String, val message: String) : BacktestProgress
    data class Stopped(override val strategy: String) : BacktestProgress
}

/** Another backtest or analysis runs on the server: it does one at a time. */
class BacktestServerBusyException : Exception("The server is busy with another backtest or analysis.")

/**
 * Starts backtests and follows them to their end, whatever screen is open: per server, as each runs
 * one at a time. FreqTrade runs on by itself, so it's only asked while the app is in front.
 */
class BacktestRunner(
    bots: BotLocalDataSource,
    private val remote: BacktestJobDataSource,
    private val results: BacktestResults,
    lifecycle: AppLifecycle,
    private val scope: CoroutineScope,
    every: Duration = 1.seconds
) {
    private val follower = ServerJobFollower(bots, lifecycle, every)
    private val _runs = MutableStateFlow<Map<Long, BacktestProgress>>(emptyMap())

    /** Per server, the backtest that's running, or how the last one ended until it's [dismiss]ed. */
    val runs: StateFlow<Map<Long, BacktestProgress>> = _runs.asStateFlow()

    /** Two starts, or a start and a [look], never follow one server twice. */
    private val lock = Mutex()

    private fun isFollowed(serverId: Long) = _runs.value[serverId] is BacktestProgress.Running

    /** Starts [request], with [botId]'s setup if it's a bot's; throws when the server can't be reached or refuses. */
    suspend fun start(server: Bot, request: BacktestRequest, botId: Long? = null) = lock.withLock {
        if (isFollowed(server.id)) throw BacktestServerBusyException()
        // The form can be closed meanwhile: once it's asked, the run is there and has to be followed.
        withContext(NonCancellable) {
            try {
                remote.start(server, request)
            } catch (e: BotApiException) {
                throw if ("already running" in e.message.orEmpty()) BacktestServerBusyException() else e
            }
            // Beside the run, not before it: a server can take seconds to load a strategy.
            follow(server, request.strategy, botId, scope.async { printOf(server, request) })
        }
    }

    /** What it runs, asked as it starts: the file can have changed since the form read it. Null when that fails. */
    private suspend fun printOf(server: Bot, request: BacktestRequest): StrategyPrint? = try {
        remote.strategy(server, request.strategy).print(request.parameters)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Follows a backtest [server] is running that wasn't started here, or was before the app was closed. */
    suspend fun look(server: Bot) = lock.withLock {
        if (isFollowed(server.id)) return@withLock
        val running = try {
            remote.isRunning(server)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (running) follow(server, strategy = "")
    }

    fun stop(serverId: Long) = change(serverId) { it.copy(stopping = true) }

    /** Forgets how the last one ended. */
    fun dismiss(serverId: Long) = _runs.update { if (it[serverId] is BacktestProgress.Running) it else it - serverId }

    private fun follow(server: Bot, strategy: String, botId: Long? = null, print: Deferred<StrategyPrint?>? = null) {
        _runs.update { it + (server.id to BacktestProgress.Running(strategy, botId = botId)) }
        scope.launch {
            val end = follower.untilEnd(server, unreachable = { change(server.id) { it.copy(unreachable = true) } }) { now ->
                // Each time: FreqTrade forgets it while it loads the candles.
                if (isStopping(server.id)) tryStop(now)
                when (val job = remote.job(now)) {
                    is BacktestJob.Running -> {
                        change(server.id) { it.copy(step = job.step, progress = job.progress, trades = job.trades, unreachable = false) }
                        null
                    }
                    else -> endOf(server.id, strategy, botId, job)
                }
            }
            _runs.update { if (end == null) it - server.id else it + (server.id to end) }
            val key = (end as? BacktestProgress.Finished)?.key ?: return@launch
            // Another name is another's run, started on the server meanwhile.
            print?.await()?.takeIf { it.strategy == key.strategy }?.let { results.remember(key, it) }
        }
    }

    /** FreqTrade refuses it until the backtest is set up; how that goes is still worth asking. */
    private suspend fun tryStop(server: Bot) = try {
        remote.stop(server)
    } catch (_: BotApiException) {
    }

    private fun endOf(serverId: Long, strategy: String, botId: Long?, job: BacktestJob): BacktestProgress = when (job) {
        is BacktestJob.Ended -> {
            val name = job.strategy.ifBlank { strategy }
            val key = job.filename?.let { BacktestKey(serverId, it, name) }
            if (key != null && job.profit != null) results.remember(key, job.profit)
            // Another name is another's run, as below.
            BacktestProgress.Finished(name, key, job.profit, botId.takeIf { name == strategy })
        }
        // Stopping is a failure to FreqTrade, whoever asked for it. One that failed by itself first says why.
        is BacktestJob.Failed ->
            if (STOPPED in job.message) BacktestProgress.Stopped(strategy)
            else BacktestProgress.Failed(strategy, job.message.ifBlank { "FreqTrade didn't say why. Its log does." })
        else ->
            if (isStopping(serverId)) BacktestProgress.Stopped(strategy)
            else BacktestProgress.Failed(strategy, "The server no longer knows of it. It may have been restarted.")
    }

    private fun isStopping(serverId: Long) = (_runs.value[serverId] as? BacktestProgress.Running)?.stopping == true

    private fun change(serverId: Long, to: (BacktestProgress.Running) -> BacktestProgress.Running) = _runs.update { all ->
        val running = all[serverId] as? BacktestProgress.Running ?: return@update all
        all + (serverId to to(running))
    }

    private companion object {
        /** FreqTrade's error for a backtest that was stopped. */
        const val STOPPED = "Stop requested"
    }
}
