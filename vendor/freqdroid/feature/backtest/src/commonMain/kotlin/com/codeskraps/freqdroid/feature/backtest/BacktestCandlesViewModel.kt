package com.codeskraps.freqdroid.feature.backtest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.backtest.BacktestServerGoneException
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * @property store what the server has; null until it has answered.
 * @property loadError why it couldn't be asked.
 * @property bots the trading bots whose pairs can be filled in.
 */
data class BacktestCandlesState(
    val server: Bot? = null,
    val store: CandleStore? = null,
    val loadError: String? = null,
    val form: CandleForm = CandleForm(),
    val bots: List<Bot> = emptyList(),
    /** What filling in from a bot couldn't do. */
    val fillNote: String? = null,
    val starting: Boolean = false,
    val startError: String? = null,
    val progress: DownloadProgress? = null
) {
    val problems: CandleProblems get() = store?.let { form.problems(it) } ?: CandleProblems()
    val canStart: Boolean
        get() = store?.canDownload == true && !starting && progress !is DownloadProgress.Running && problems.none
}

/** The candles on a backtest server, and the form that downloads more. The download is [CandleDownloader]'s, and goes on without it. */
class BacktestCandlesViewModel(
    private val bots: BotLocalDataSource,
    private val remote: CandleDownloadDataSource,
    private val downloader: CandleDownloader,
    private val cache: BotStatsCacheLocalDataSource,
    private val settings: SettingsLocalDataSource,
    private val now: () -> Long = ::currentTimeMillis
) : ViewModel() {

    private val _state = MutableStateFlow(BacktestCandlesState())
    val state: StateFlow<BacktestCandlesState> = _state.asStateFlow()

    private var serverId: Long? = null
    private var loading: Job? = null

    init {
        viewModelScope.launch {
            downloader.downloads.collect { all ->
                val before = _state.value.progress
                val progress = all[serverId]
                _state.update { it.copy(progress = progress) }
                // What it has now, whatever became of it.
                if (before is DownloadProgress.Running && progress != null && progress !is DownloadProgress.Running) {
                    // "The server is busy" no longer holds.
                    _state.update { it.copy(startError = null) }
                    load()
                }
            }
        }
    }

    /** For [id]'s server; does nothing when it is already, so the screen can ask on every visit. */
    fun open(id: Long) {
        if (serverId == id) return
        serverId = id
        _state.value = BacktestCandlesState(progress = downloader.downloads.value[id])
        load()
    }

    fun load() {
        val id = serverId ?: return
        _state.update { it.copy(loadError = null) }
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val server = bots.getBotById(id) ?: throw BacktestServerGoneException()
                _state.update { it.copy(server = server, bots = bots.getEnabledBots()) }
                val store = remote.store(server)
                _state.update {
                    // The first time: what was downloaded last here, else what's there, brought up to date.
                    val form = if (it.store != null) it.form else saved(id) ?: CandleForm(store.pairs.joinToString(", "), store.timeframes)
                    it.copy(store = store, form = form)
                }
                downloader.look(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadError = e.message ?: "The server didn't answer.") }
            }
        }
    }

    fun edit(change: (CandleForm) -> CandleForm) = _state.update { it.copy(form = change(it.form), startError = null, fillNote = null) }

    /** The pairs the server has candles of. */
    fun fillFromStore() = edit { form -> form.copy(pairs = _state.value.store?.pairs.orEmpty().joinToString(", ")) }

    /** The pairs [bot] trades. */
    fun fillFrom(bot: Bot) {
        viewModelScope.launch {
            val pairs = cache.observePairlist(bot.id).first()?.value?.whitelist.orEmpty()
            val store = _state.value.store ?: return@launch
            if (pairs.isEmpty()) _state.update { it.copy(fillNote = "${bot.name} hasn't said yet which pairs it trades.") }
            else edit { it.copy(pairs = store.named(pairs).joinToString(", ")) }
        }
    }

    fun start() {
        val server = _state.value.server ?: return
        if (!_state.value.canStart) return
        val form = _state.value.form
        _state.update { it.copy(starting = true, startError = null) }
        viewModelScope.launch {
            settings.putString(ViewStateKeys.candleForm(server.id), json.encodeToString(CandleForm.serializer(), form))
            val error = try {
                // As it's saved now: its login can have been edited since.
                downloader.start(bots.getBotById(server.id) ?: throw BacktestServerGoneException(), form.toRequest(now()))
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "The server refused it."
            }
            if (serverId == server.id) _state.update { it.copy(starting = false, startError = error) }
        }
    }

    fun dismiss() {
        serverId?.let(downloader::dismiss)
    }

    private fun saved(id: Long): CandleForm? = try {
        settings.getString(ViewStateKeys.candleForm(id), "").ifBlank { null }?.let { json.decodeFromString(CandleForm.serializer(), it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}
