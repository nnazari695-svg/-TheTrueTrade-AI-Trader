package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BotAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface BacktestResultState {
    data object Loading : BacktestResultState
    data class Failed(val message: String) : BacktestResultState
    class Open(val session: BacktestSession) : BacktestResultState
}

/**
 * Opens one saved backtest for a screen of it (the result, one of its rows or trades): each has a
 * [BacktestSession] of its own over the same result, which [BacktestResults] keeps.
 */
internal class BacktestResultViewModel(
    private val results: BacktestResults,
    private val openSession: suspend (serverId: Long, BacktestResult) -> BacktestSession
) : ViewModel() {

    private val _state = MutableStateFlow<BacktestResultState>(BacktestResultState.Loading)
    val state: StateFlow<BacktestResultState> = _state.asStateFlow()

    private var key: BacktestKey? = null
    private var job: Job? = null

    /** Opens [key]; does nothing when it's open or on its way, so a screen can ask on every visit. */
    fun open(key: BacktestKey) {
        if (this.key == key) return
        this.key = key
        load(key)
    }

    fun retry() {
        key?.let(::load)
    }

    private fun load(key: BacktestKey) {
        job?.cancel()
        _state.value = BacktestResultState.Loading
        job = viewModelScope.launch {
            val session = try {
                openSession(key.serverId, results.result(key))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Throwable: a result can be too big for the memory a phone or a browser gives an app.
                _state.value = BacktestResultState.Failed(messageOf(e))
                return@launch
            }
            _state.value = BacktestResultState.Open(session)
            // The curve candle by candle is another big download: the pages show without it meanwhile.
            try {
                results.equity(key)?.let { session.showEquity(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // The balance after each close stays.
            }
        }
    }

    override fun onCleared() {
        (_state.value as? BacktestResultState.Open)?.session?.close()
    }
}

internal fun messageOf(e: Throwable): String = when {
    e is BotAuthException -> "The server refused the login. Check its username and password in Settings → Bots."
    e is Error && e !is NotImplementedError -> "This backtest is too big for this device to open."
    else -> e.message?.takeIf { it.isNotBlank() && it.length <= 200 } ?: "Couldn't reach the server."
}
