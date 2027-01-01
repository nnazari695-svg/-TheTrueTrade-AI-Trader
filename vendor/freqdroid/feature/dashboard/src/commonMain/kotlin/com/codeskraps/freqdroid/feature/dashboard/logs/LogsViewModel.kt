package com.codeskraps.freqdroid.feature.dashboard.logs

import com.codeskraps.freqdroid.feature.common.navigation.sameConnectionAs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val LOG_LIMIT = 500

/** How often Auto-load fetches the logs while the screen is on. */
internal const val AUTO_LOAD_INTERVAL_MS = 5_000L

data class LogsState(
    val entries: List<LogEntry> = emptyList(),
    /**
     * The key of [entries]' first line; line i's is `firstKey + i`. A line keeps its key across
     * fetches ([logShift]), so the list holds its place when older lines drop off the top.
     */
    val firstKey: Long = 0L,
    val isLoading: Boolean = true,
    /** A refresh from the toolbar is running (Auto-load's fetches don't show). */
    val isRefreshing: Boolean = false,
    val error: String? = null,
    /** Fetch every [AUTO_LOAD_INTERVAL_MS] while the screen is on; kept across restarts. */
    val autoLoad: Boolean = false
)

class LogsViewModel(
    private val remoteDataSource: BotStatsRemoteDataSource,
    private val settings: SettingsLocalDataSource
) : ViewModel() {

    private val _state = MutableStateFlow(LogsState(autoLoad = savedAutoLoad()))
    val state: StateFlow<LogsState> = _state.asStateFlow()

    private var currentBot: Bot? = null
    private var resumed = false
    private var autoLoadJob: Job? = null

    fun setBot(bot: Bot) {
        // Same server and credentials: keep the fresh copy (name, order) without a reload.
        // A URL or credential edit on the same id falls through and restarts everything.
        if (bot.sameConnectionAs(currentBot)) { currentBot = bot; return }
        currentBot = bot
        _state.value = LogsState(isLoading = true, autoLoad = _state.value.autoLoad)
        viewModelScope.launch { fetch(manual = false) }
    }

    fun refresh() {
        viewModelScope.launch { fetch(manual = true) }
    }

    fun setAutoLoad(on: Boolean) {
        settings.putString(ViewStateKeys.LOGS_AUTO_LOAD, on.toString())
        _state.update { it.copy(autoLoad = on) }
        updateAutoLoad()
    }

    /** The screen is on ([on] true) or left or in the background: Auto-load runs only while on. */
    fun setResumed(on: Boolean) {
        resumed = on
        updateAutoLoad()
    }

    private fun updateAutoLoad() {
        if (resumed && _state.value.autoLoad) {
            if (autoLoadJob?.isActive == true) return
            autoLoadJob = viewModelScope.launch {
                while (true) {
                    delay(AUTO_LOAD_INTERVAL_MS)
                    fetch(manual = false)
                }
            }
        } else {
            autoLoadJob?.cancel()
            autoLoadJob = null
        }
    }

    private fun savedAutoLoad(): Boolean = settings.getString(ViewStateKeys.LOGS_AUTO_LOAD, "") == "true"

    private suspend fun fetch(manual: Boolean) {
        val bot = currentBot ?: return
        if (manual) _state.update { it.copy(isRefreshing = true) }
        try {
            val entries = remoteDataSource.fetchLogs(bot, LOG_LIMIT)
            // Another bot (or its server changed) while this one loaded: not its logs.
            if (!bot.sameConnectionAs(currentBot)) return
            _state.update {
                it.copy(
                    entries = entries,
                    firstKey = it.firstKey + logShift(it.entries, entries),
                    isLoading = false,
                    isRefreshing = false,
                    error = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isLoading = false, isRefreshing = false, error = e.message) }
        }
    }
}

/**
 * How many lines [old] lost from its top to become [new]: FreqTrade's `/logs` returns the latest
 * lines, so a later fetch is [old] without its oldest lines, plus the new ones. The smallest
 * such shift whose remaining lines start [new]; with nothing in common, all of [old].
 */
internal fun logShift(old: List<LogEntry>, new: List<LogEntry>): Int {
    if (old.isEmpty()) return 0
    for (shift in 0..old.size) {
        val rest = old.size - shift
        if (rest > new.size) continue
        if ((0 until rest).all { old[shift + it] == new[it] }) return shift
    }
    return old.size
}
