package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ClosedTradesState(
    /** The scope's closed trades in [currency]. */
    val trades: List<Trade> = emptyList(),
    /** What the scope's closed trades made their profit in, the one with the most trades first. */
    val currencies: List<String> = emptyList(),
    /** The one shown: amounts in different currencies can't be added up. */
    val currency: String = "",
    val isLoading: Boolean = true,
)

/** The cached closed trades of the Stats scope, one currency at a time: Calendar, Best / worst and What if. */
class ClosedTradesViewModel(
    tradeLocalDataSource: TradeLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(ClosedTradesState())
    val state: StateFlow<ClosedTradesState> = _state.asStateFlow()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)
    private val picked = MutableStateFlow<String?>(null)

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    fun setCurrency(currency: String) {
        picked.value = currency
    }

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope, picked,
                engine.closedTradesPending(botLocalDataSource, scope)
            ) { all, botId, picked, pending ->
                val byCurrency = all.filter { botId == null || it.botId == botId }.groupBy { quoteCurrency(it.pair) }
                val currencies = byCurrency.entries.sortedByDescending { it.value.size }.map { it.key }
                val shown = picked?.takeIf { it in byCurrency } ?: currencies.firstOrNull().orEmpty()
                ClosedTradesState(byCurrency[shown].orEmpty(), currencies, shown, isLoading = byCurrency.isEmpty() && pending)
            }.collect { _state.value = it }
        }
    }
}
