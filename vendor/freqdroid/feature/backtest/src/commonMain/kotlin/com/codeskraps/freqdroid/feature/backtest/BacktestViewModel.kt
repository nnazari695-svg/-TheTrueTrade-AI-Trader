package com.codeskraps.freqdroid.feature.backtest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.backtest.BacktestRunner
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestServerGoneException
import com.codeskraps.freqdroid.domain.backtest.isSameServer
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.usecase.SetBotKindUseCase
import com.codeskraps.freqdroid.feature.common.navigation.MAX_COMPARED
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a backtest server's last check said. */
enum class ServerCheck {
    CHECKING, READY, UNAUTHORIZED, UNREACHABLE,

    /** It answers, but was started again as a trading bot: the user decides whether to move it. */
    NOW_TRADING
}

/**
 * A saved server and what's on it.
 *
 * @property runs its saved backtests, the newest first; null until they've been listed once.
 * @property runsError why the last listing failed; [runs] keeps the ones from before.
 */
data class BacktestServer(
    val bot: Bot,
    val check: ServerCheck = ServerCheck.CHECKING,
    val runs: List<BacktestRun>? = null,
    val runsError: String? = null
)

/**
 * What's being done to a saved run.
 *
 * @property alsoDeletes the other strategies in its file, which go with it.
 */
data class RunAction(
    val key: BacktestKey,
    val notes: String,
    val alsoDeletes: List<String> = emptyList(),
    val working: Boolean = false,
    val error: String? = null,
    /** It's gone from the server; an opened result of it can close. */
    val deleted: Boolean = false
)

/** @property servers null until the saved ones are read. */
data class BacktestState(
    val servers: List<BacktestServer>? = null,
    /** Per server, what the runs opened so far made, by [BacktestResults.profitKey]. */
    val profits: Map<Long, Map<String, Double>> = emptyMap(),
    /** Per server, the backtest it's running, or how the last one ended. */
    val progress: Map<Long, BacktestProgress> = emptyMap(),
    /** Per server, the candles it's downloading, or how the last download ended. */
    val downloads: Map<Long, DownloadProgress> = emptyMap(),
    /** The enabled trading bots' names, to compare a run with the bot it was for. */
    val bots: Map<Long, String> = emptyMap(),
    val action: RunAction? = null,
    private val ticked: List<BacktestKey> = emptyList()
) {
    /** The runs ticked to compare, in that order; one that's no longer listed isn't. */
    val picked: List<BacktestKey>
        get() = ticked.filter { key ->
            servers.orEmpty().any { server ->
                server.bot.id == key.serverId && server.check != ServerCheck.NOW_TRADING &&
                    server.runs.orEmpty().any { it.filename == key.filename && it.strategy == key.strategy }
            }
        }

    /** Ticks or unticks [key]; [MAX_COMPARED] at most. */
    internal fun toggled(key: BacktestKey): BacktestState = when {
        key in picked -> copy(ticked = picked - key)
        picked.size >= MAX_COMPARED -> this
        else -> copy(ticked = picked + key)
    }

    internal fun cleared(): BacktestState = copy(ticked = emptyList())
}

/** The Backtest tab: the saved backtest servers, whether each answers, and its saved runs. */
class BacktestViewModel(
    private val bots: BotLocalDataSource,
    private val remote: BotStatsRemoteDataSource,
    private val setBotKind: SetBotKindUseCase,
    private val backtests: BacktestDataSource,
    private val results: BacktestResults,
    private val runner: BacktestRunner,
    private val downloader: CandleDownloader
) : ViewModel() {

    private val _state = MutableStateFlow(BacktestState())
    val state: StateFlow<BacktestState> = _state.asStateFlow()

    private val checks = mutableMapOf<Long, Job>()

    init {
        viewModelScope.launch {
            bots.observeAllBots().collect { all ->
                val before = _state.value.servers.orEmpty().associateBy { it.bot.id }
                val servers = all.filter { it.kind == BotKind.BACKTEST }.map { bot ->
                    // Edited (another address or login), what was said before no longer holds.
                    before[bot.id]?.takeIf { it.bot.isSameServer(bot) }?.copy(bot = bot) ?: BacktestServer(bot)
                }
                servers.forEach { results.loadProfits(it.bot.id) }
                val trading = all.filter { it.kind == BotKind.TRADING && it.isEnabled }.names
                _state.update { it.copy(servers = servers, bots = trading) }
                servers.filter { before[it.bot.id]?.bot?.isSameServer(it.bot) != true }.forEach { check(it.bot) }
            }
        }
    }

    init {
        viewModelScope.launch {
            results.profits.collect { profits -> _state.update { it.copy(profits = profits) } }
        }
        viewModelScope.launch {
            downloader.downloads.collect { downloads -> _state.update { it.copy(downloads = downloads) } }
        }
        viewModelScope.launch {
            runner.runs.collect { runs ->
                val before = _state.value.progress
                _state.update { it.copy(progress = runs) }
                // Saved now, unless it failed.
                runs.filter { (id, now) -> now is BacktestProgress.Finished && before[id] != now }.keys.forEach { id ->
                    bots.getBotById(id)?.let { listRuns(it) }
                }
            }
        }
    }

    /** Asks every server again, keeping what each last said meanwhile. */
    fun refresh() {
        _state.value.servers.orEmpty().forEach { check(it.bot) }
    }

    /** Ticks a run to compare, or unticks it. */
    fun togglePicked(key: BacktestKey) = _state.update { it.toggled(key) }

    fun clearPicked() = _state.update { it.cleared() }

    fun stop(serverId: Long) = runner.stop(serverId)

    /** Forgets how the server's last backtest ended. */
    fun dismiss(serverId: Long) = runner.dismiss(serverId)

    /** Forgets how the server's last download ended. */
    fun dismissDownload(serverId: Long) = downloader.dismiss(serverId)

    /** Opens what can be done to a saved run. */
    fun act(key: BacktestKey) = _state.update { state ->
        val runs = state.servers.orEmpty().firstOrNull { it.bot.id == key.serverId }?.runs.orEmpty().filter { it.filename == key.filename }
        val run = runs.firstOrNull { it.strategy == key.strategy } ?: return@update state
        state.copy(action = RunAction(key, run.notes, (runs - run).map { it.strategy }))
    }

    fun endAction() = _state.update { it.copy(action = null) }

    fun saveNotes(notes: String) = work("Couldn't save the notes.") { server, action ->
        backtests.setNotes(server, action.key.filename, action.key.strategy, notes.trim())
        endAction()
        listRuns(server)
    }

    fun delete() = work("Couldn't delete it.") { server, action ->
        backtests.delete(server, action.key.filename)
        results.forget(server.id, action.key.filename)
        // The run that just finished: its card would open a file that's gone.
        val last = _state.value.progress[server.id]
        if (last is BacktestProgress.Finished && last.key?.filename == action.key.filename) runner.dismiss(server.id)
        update(server) { s -> s.copy(runs = s.runs?.filter { it.filename != action.key.filename }) }
        _state.update { it.copy(action = action.copy(deleted = true)) }
    }

    private fun work(failure: String, block: suspend (Bot, RunAction) -> Unit) {
        val action = _state.value.action?.takeIf { !it.working && !it.deleted } ?: return
        _state.update { it.copy(action = action.copy(working = true, error = null)) }
        viewModelScope.launch {
            try {
                block(bots.getBotById(action.key.serverId) ?: throw BacktestServerGoneException(), action)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = e.message?.takeIf { it.isNotBlank() }?.let { "$failure $it" } ?: failure
                _state.update { it.copy(action = action.copy(error = why)) }
            }
        }
    }

    fun moveToBots(id: Long) {
        viewModelScope.launch { setBotKind(id, BotKind.TRADING) }
    }

    private fun check(bot: Bot) {
        checks.remove(bot.id)?.cancel()
        checks[bot.id] = viewModelScope.launch {
            val result = if (bot.needsCredentials) ServerCheck.UNAUTHORIZED else try {
                if (remote.fetchBotKind(bot) == BotKind.BACKTEST) ServerCheck.READY else ServerCheck.NOW_TRADING
            } catch (e: CancellationException) {
                throw e
            } catch (_: BotAuthException) {
                ServerCheck.UNAUTHORIZED
            } catch (_: Exception) {
                ServerCheck.UNREACHABLE
            }
            update(bot) { it.copy(check = result) }
            if (result == ServerCheck.READY) {
                listRuns(bot)
                runner.look(bot)
                downloader.look(bot)
            }
        }
    }

    private suspend fun listRuns(bot: Bot) {
        try {
            // A file and strategy name one run: the list is keyed by them.
            val runs = backtests.runs(bot).distinctBy { it.filename to it.strategy }
            update(bot) { it.copy(runs = runs, runsError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val why = when {
                // `/backtest/history` came with API 2.15.
                e is BotApiException && e.statusCode == 404 -> "This FreqTrade is too old to list its saved backtests."
                else -> "Couldn't list the saved backtests."
            }
            update(bot) { it.copy(runsError = why) }
        }
    }

    private fun update(bot: Bot, change: (BacktestServer) -> BacktestServer) = _state.update { state ->
        state.copy(servers = state.servers?.map { if (it.bot.id == bot.id) change(it) else it })
    }
}
