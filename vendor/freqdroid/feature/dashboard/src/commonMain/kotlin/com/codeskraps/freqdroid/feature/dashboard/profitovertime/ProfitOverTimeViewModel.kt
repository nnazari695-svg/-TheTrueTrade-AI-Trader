package com.codeskraps.freqdroid.feature.dashboard.profitovertime

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import kotlinx.coroutines.flow.combine
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.common.util.ProfitBucket
import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.common.util.buildProfitBuckets
import com.codeskraps.freqdroid.feature.common.util.todayUtcDateParts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStats
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind

// /daily's balance changes with a close (the engine refreshes it then) or a new day.
private const val STAKE_SYNC_INTERVAL_MS = 15 * 60_000L

/** Every bot in scope's balance, by id; null while one is missing or its bot doesn't send it. */
internal fun stakesOf(stats: CachedStats<TotalStake>): Map<Long, Double>? {
    if (stats.bots.isEmpty()) return null
    val byBot = stats.perBot.associate { (bot, stake) -> bot.id to stake.amount }
    return stats.bots.associate { bot -> bot.id to (byBot[bot.id] ?: return null) }
}

class ProfitOverTimeViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val settings: SettingsLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    cache: BotStatsCacheLocalDataSource,
    engine: SyncEngine,
    /** The day the bars end at: a backtest's last. */
    private val today: () -> DateParts = ::todayUtcDateParts
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProfitOverTimeState(
            period = settings.getEnum(ViewStateKeys.STATS_PROFIT_PERIOD, BucketPeriod.DAY),
            mode = settings.getEnum(ViewStateKeys.STATS_PROFIT_MODE, BucketMode.ABSOLUTE)
        )
    )
    val state: StateFlow<ProfitOverTimeState> = _state.asStateFlow()

    // Cache trades so we can re-bucket on period/mode change without re-querying
    private var cachedTrades: List<Trade> = emptyList()

    /** Each bot in scope's FreqTrade balance; null until every one is known. */
    private var totalStakes: Map<Long, Double>? = null

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)

    /** FreqTrade's balance for the percentages (`/daily`), cache first. */
    private val stakeSync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.TotalStake, STAKE_SYNC_INTERVAL_MS,
        observe = cache::observeTotalStake
    )

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
        stakeSync.setScope(botId)
    }

    fun startAutoSync() = stakeSync.start()

    fun stopAutoSync() = stakeSync.stop()

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope, stakeSync.state,
                engine.closedTradesPending(botLocalDataSource, scope)
            ) { trades, botId, stakes, pending ->
                val inScope = if (botId == null) trades else trades.filter { it.botId == botId }
                Triple(inScope, stakes.takeIf { it.scope == botId }?.let(::stakesOf), pending)
            }.collect { (trades, stakes, pending) ->
                cachedTrades = trades
                totalStakes = stakes
                _state.update { current ->
                    current.copy(
                        buckets = buildProfitBuckets(trades, current.period, today = today(), totalStakes = stakes),
                        isLoading = trades.isEmpty() && pending
                    )
                }
            }
        }
    }

    fun setPeriod(period: BucketPeriod) {
        settings.putEnum(ViewStateKeys.STATS_PROFIT_PERIOD, period)
        _state.update { current ->
            current.copy(
                period = period,
                buckets = buildProfitBuckets(cachedTrades, period, today = today(), totalStakes = totalStakes)
            )
        }
    }

    fun setMode(mode: BucketMode) {
        settings.putEnum(ViewStateKeys.STATS_PROFIT_MODE, mode)
        _state.update { current ->
            current.copy(mode = mode)
        }
    }
}
