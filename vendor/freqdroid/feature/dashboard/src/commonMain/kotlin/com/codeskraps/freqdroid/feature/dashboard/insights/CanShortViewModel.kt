package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Whether a bot can short only changes with its config: no need to ask often. */
private const val CONFIG_INTERVAL_MS = 30 * 60_000L

/**
 * Whether Stats has a Long / Short page: a bot in view can short (futures, or `short_allowed`), or
 * has closed shorts from when it could. Null while that isn't known yet.
 */
internal class CanShortViewModel(
    botLocalDataSource: BotLocalDataSource,
    cache: BotStatsCacheLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow<Boolean?>(null)
    val state: StateFlow<Boolean?> = _state.asStateFlow()

    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.General, CONFIG_INTERVAL_MS,
        observe = cache::observeGeneralInfo
    )

    init {
        viewModelScope.launch {
            combine(sync.state, tradeLocalDataSource.observeClosedTrades()) { stats, closed ->
                val bots = stats.bots.map { it.id }.toSet()
                when {
                    stats.perBot.any { (_, info) -> info.shortAllowed } -> true
                    closed.any { it.isShort && it.botId in bots } -> true
                    stats.isLoading -> null
                    else -> false
                }
            }.collect { _state.value = it }
        }
    }

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    fun setScope(botId: Long?) = sync.setScope(botId)

    fun startAutoSync() = sync.start()

    fun stopAutoSync() = sync.stop()
}
