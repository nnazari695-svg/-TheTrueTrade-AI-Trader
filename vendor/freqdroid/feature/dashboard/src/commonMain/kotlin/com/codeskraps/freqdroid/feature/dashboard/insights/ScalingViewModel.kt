package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** A bot's config only changes now and then: no need to ask often. */
private const val CONFIG_INTERVAL_MS = 30 * 60_000L

internal data class ScalingState(
    /**
     * Stats has an Adds / trims page: a bot in view adjusts positions (`position_adjustment_enable`),
     * or a closed trade of one had more than one entry or exit. Null while that isn't known yet.
     */
    val scales: Boolean? = null,
    /** The closed trades' fills of the bots in view. */
    val fills: List<Fill> = emptyList(),
    /** Each bot's add limit (-1 none); null where it hasn't said. */
    val maxAdds: Map<Long, Int?> = emptyMap(),
)

/** The scope's closed fills and add limits: whether Stats has Adds / trims, and what it reads. */
internal class ScalingViewModel(
    botLocalDataSource: BotLocalDataSource,
    cache: BotStatsCacheLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(ScalingState())
    val state: StateFlow<ScalingState> = _state.asStateFlow()

    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.General, CONFIG_INTERVAL_MS,
        observe = cache::observeGeneralInfo
    )

    init {
        viewModelScope.launch {
            combine(sync.state, tradeLocalDataSource.observeFills(open = false)) { stats, all ->
                val bots = stats.bots.map { it.id }.toSet()
                val fills = all.filter { it.botId in bots }
                val scales = when {
                    stats.perBot.any { (_, info) -> info.positionAdjustmentEnable } -> true
                    anyScaled(fills) -> true
                    stats.isLoading -> null
                    else -> false
                }
                ScalingState(scales, fills, stats.perBot.associate { (bot, info) -> bot.id to info.maxEntryPositionAdjustment })
            }.collect { _state.value = it }
        }
    }

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    fun setScope(botId: Long?) = sync.setScope(botId)

    fun startAutoSync() = sync.start()

    fun stopAutoSync() = sync.stop()
}
