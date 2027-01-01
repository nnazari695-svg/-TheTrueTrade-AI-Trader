package com.codeskraps.freqdroid.feature.dashboard.profitdistribution

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.getInt
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import com.codeskraps.freqdroid.domain.viewstate.putInt
import kotlinx.coroutines.flow.combine
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ProfitDistributionViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val settings: SettingsLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProfitDistributionState(
            mode = settings.getEnum(ViewStateKeys.STATS_DISTRIBUTION_MODE, BucketMode.RELATIVE),
            binSize = settings.getInt(ViewStateKeys.STATS_DISTRIBUTION_BINS, 10)
                .takeIf { it in BIN_SIZES } ?: 10
        )
    )
    val state: StateFlow<ProfitDistributionState> = _state.asStateFlow()

    private var cachedTrades: List<Trade> = emptyList()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope,
                engine.closedTradesPending(botLocalDataSource, scope)
            ) { trades, botId, pending ->
                (if (botId == null) trades else trades.filter { it.botId == botId }) to pending
            }.collect { (trades, pending) ->
                cachedTrades = trades
                _state.update { current ->
                    current.binned(trades).copy(isLoading = trades.isEmpty() && pending)
                }
            }
        }
    }

    fun setBinSize(binSize: Int) {
        settings.putInt(ViewStateKeys.STATS_DISTRIBUTION_BINS, binSize)
        _state.update { current -> current.copy(binSize = binSize).binned(cachedTrades) }
    }

    fun setMode(mode: BucketMode) {
        settings.putEnum(ViewStateKeys.STATS_DISTRIBUTION_MODE, mode)
        _state.update { current -> current.copy(mode = mode).binned(cachedTrades) }
    }
}

/** [trades] binned, with their averages, in this state's mode and bin count. */
internal fun ProfitDistributionState.binned(trades: List<Trade>): ProfitDistributionState {
    val values = trades.profits(mode)
    return copy(
        bins = binProfits(values, binSize),
        averageWin = averageWin(values),
        averageLoss = averageLoss(values)
    )
}

/** Each trade's profit: in stake currency, or in % of its stake. */
internal fun List<Trade>.profits(mode: BucketMode): List<Double> = when (mode) {
    BucketMode.ABSOLUTE -> map { it.profitAbs }
    BucketMode.RELATIVE -> map { it.profitRatio * 100.0 }
}
