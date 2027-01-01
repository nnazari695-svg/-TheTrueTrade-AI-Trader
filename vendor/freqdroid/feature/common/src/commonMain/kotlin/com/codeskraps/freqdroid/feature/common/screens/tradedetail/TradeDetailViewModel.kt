package com.codeskraps.freqdroid.feature.common.screens.tradedetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.usecase.GetTradeCustomDataUseCase
import com.codeskraps.freqdroid.domain.usecase.GetTradeDetailUseCase
import com.codeskraps.freqdroid.domain.usecase.GetCachedTradeDetailUseCase
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.feature.common.ui.TradeAction
import com.codeskraps.freqdroid.feature.common.ui.TradeActionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TradeDetailViewModel(
    private val getTradeDetailUseCase: GetTradeDetailUseCase,
    private val getCachedTradeDetailUseCase: GetCachedTradeDetailUseCase,
    private val tradeActionDataSource: TradeActionDataSource,
    private val getTradeCustomDataUseCase: GetTradeCustomDataUseCase,
    private val settings: SettingsLocalDataSource
) : ViewModel() {

    private val _state = MutableStateFlow(
        TradeDetailState(
            strategyDataExpanded = settings.getString(ViewStateKeys.TRADE_STRATEGY_DATA_EXPANDED, "") != "false"
        )
    )
    val state: StateFlow<TradeDetailState> = _state.asStateFlow()

    fun load(botId: Long, tradeId: Int) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            // The cached trade first, so the screen has something while the bot answers, and
            // still something when it doesn't.
            if (_state.value.detail == null) {
                val cached = try {
                    getCachedTradeDetailUseCase(botId, tradeId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (cached != null) _state.update { if (it.detail == null) it.copy(detail = cached, isCached = true) else it }
            }
            try {
                val detail = getTradeDetailUseCase(botId, tradeId)
                _state.update { it.copy(detail = detail, isCached = false, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = tradeDetailError(e), isLoading = false) }
            }
        }
        // Alongside, not part of the trade: a failure only leaves the section out.
        viewModelScope.launch {
            val data = try {
                getTradeCustomDataUseCase(botId, tradeId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _state.update { it.copy(customData = data) }
        }
    }

    /** Opens or closes Strategy data, on every trade from now on. */
    fun setStrategyDataExpanded(expanded: Boolean) {
        settings.putString(ViewStateKeys.TRADE_STRATEGY_DATA_EXPANDED, expanded.toString())
        _state.update { it.copy(strategyDataExpanded = expanded) }
    }

    val tradeActions = TradeActionHandler(viewModelScope, tradeActionDataSource) { action ->
        when (action) {
            // Order list and has_open_orders changed. If an unfilled entry was cancelled
            // the trade is gone and the reload shows the bot's "Trade not found".
            is TradeAction.CancelOpenOrder -> load(action.trade.botId, action.trade.tradeId)
            // Rates, orders and fees may have changed on the exchange.
            is TradeAction.Reload -> load(action.trade.botId, action.trade.tradeId)
            is TradeAction.Delete -> _state.update { it.copy(deleted = true) }
            else -> Unit
        }
    }
}

/** Why the bot's copy of a trade couldn't be had, in a line: the API's short messages as they are. */
internal fun tradeDetailError(e: Exception): String = when (e) {
    is BotAuthException -> "The bot refused the login. Check its username and password in Edit bot."
    else -> e.message?.takeIf { it.isNotBlank() && it.length <= 200 } ?: "Couldn't reach the bot."
}
