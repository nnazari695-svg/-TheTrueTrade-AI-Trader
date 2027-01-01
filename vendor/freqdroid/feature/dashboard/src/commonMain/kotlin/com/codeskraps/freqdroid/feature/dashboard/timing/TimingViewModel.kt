package com.codeskraps.freqdroid.feature.dashboard.timing

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TimingState(
    /** The scope's closed trades for the chosen direction. */
    val trades: List<Trade> = emptyList(),
    /** Whether the scope has a short trade: only then is the Long / Short filter shown. */
    val hasShorts: Boolean = false,
    val direction: TradeDirection = TradeDirection.ALL,
    val mode: TimingMode = TimingMode.TOTAL,
    val isLoading: Boolean = true,
)

/** Stats → Timing: the cached closed trades of the Stats scope, for [tradeTiming]. */
class TimingViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val settings: SettingsLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val mode = MutableStateFlow(settings.getEnum(ViewStateKeys.STATS_TIMING_MODE, TimingMode.TOTAL))

    private val _state = MutableStateFlow(TimingState(mode = mode.value))
    val state: StateFlow<TimingState> = _state.asStateFlow()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)
    private val direction = MutableStateFlow(TradeDirection.ALL)

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    fun setDirection(value: TradeDirection) {
        direction.value = value
    }

    fun setMode(value: TimingMode) {
        settings.putEnum(ViewStateKeys.STATS_TIMING_MODE, value)
        mode.value = value
    }

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope, direction, mode,
                engine.closedTradesPending(botLocalDataSource, scope)
            ) { trades, botId, dir, mode, pending ->
                val inScope = if (botId == null) trades else trades.filter { it.botId == botId }
                val hasShorts = inScope.any { it.isShort }
                val shown = when (if (hasShorts) dir else TradeDirection.ALL) {
                    TradeDirection.ALL -> inScope
                    TradeDirection.LONG -> inScope.filter { !it.isShort }
                    TradeDirection.SHORT -> inScope.filter { it.isShort }
                }
                TimingState(
                    trades = shown, hasShorts = hasShorts, direction = dir, mode = mode,
                    isLoading = inScope.isEmpty() && pending
                )
            }.collect { new -> _state.update { new } }
        }
    }
}
