package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TradeActionState(
    val pendingAction: TradeAction? = null,
    val actionLoading: Boolean = false,
    /** The last try's error, shown in the confirmation sheet, which stays open for a retry. */
    val actionError: String? = null,
    val actionResult: String? = null
)

/**
 * The confirm → run → result flow of the trade actions that call the bot (Reload, Delete,
 * Cancel open order), shared by every screen that shows a trade or an order. The actions that
 * navigate (Trade, Chart) are the screen's: see [needsConfirmation].
 */
class TradeActionHandler(
    private val scope: CoroutineScope,
    private val dataSource: TradeActionDataSource,
    private val onActionCompleted: suspend (TradeAction) -> Unit = {}
) {
    private val _state = MutableStateFlow(TradeActionState())
    val state: StateFlow<TradeActionState> = _state.asStateFlow()

    /** Asks for confirmation. Ignores the actions that navigate instead. */
    fun requestAction(action: TradeAction) {
        if (!action.needsConfirmation) return
        _state.update { TradeActionState(pendingAction = action) }
    }

    fun dismissAction() {
        if (_state.value.actionLoading) return
        _state.update { it.copy(pendingAction = null, actionError = null) }
    }

    fun dismissResult() {
        _state.update { it.copy(actionResult = null) }
    }

    fun confirmAction() {
        val action = _state.value.pendingAction ?: return
        if (_state.value.actionLoading) return
        _state.update { it.copy(actionLoading = true, actionError = null) }
        scope.launch {
            val result = try {
                val trade = action.trade
                when (action) {
                    is TradeAction.Reload -> {
                        dataSource.reloadTrade(trade.botId, trade.tradeId)
                        "Trade reloaded"
                    }
                    is TradeAction.Delete -> dataSource.deleteTrade(trade.botId, trade.tradeId)
                    is TradeAction.CancelOpenOrder -> dataSource.cancelOpenOrder(trade.botId, trade.tradeId)
                    is TradeAction.ForceExit, is TradeAction.Chart -> error("not a confirmed action")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(actionLoading = false, actionError = e.message ?: "Error") }
                return@launch
            }
            _state.update { TradeActionState(actionResult = result) }
            onActionCompleted(action)
        }
    }
}

/** The trade the action is about. */
val TradeAction.trade
    get() = when (this) {
        is TradeAction.ForceExit -> trade
        is TradeAction.Reload -> trade
        is TradeAction.Delete -> trade
        is TradeAction.Chart -> trade
        is TradeAction.CancelOpenOrder -> trade
    }

/** True for the actions that call the bot after a confirmation; false for those that navigate. */
val TradeAction.needsConfirmation: Boolean
    get() = this is TradeAction.Reload || this is TradeAction.Delete || this is TradeAction.CancelOpenOrder

/** The confirmation and result sheets for [handler]. Put it once in the screen's content. */
@Composable
fun TradeActionSheets(handler: TradeActionHandler) {
    val state by handler.state.collectAsState()
    state.pendingAction?.let { action ->
        val content = actionConfirmContent(action)
        ConfirmSheet(
            title = content.title,
            message = content.message,
            confirmLabel = content.confirmLabel,
            destructive = content.destructive,
            isLoading = state.actionLoading,
            error = state.actionError,
            onConfirm = handler::confirmAction,
            onDismiss = handler::dismissAction
        )
    }
    state.actionResult?.let { result ->
        MessageSheet(title = "Done", message = result, onDismiss = handler::dismissResult)
    }
}

/**
 * What a row's trade menu does: Trade opens the exit ticket, Chart the pair's chart, and the
 * rest go to [handler] for confirmation.
 */
@Composable
fun rememberTradeActionDispatcher(handler: TradeActionHandler): (TradeAction) -> Unit {
    val navigator = LocalAppNavigator.current
    return remember(navigator, handler) {
        { action ->
            when (action) {
                is TradeAction.ForceExit -> navigator.push(
                    AppRoute.Trade(
                        botId = action.trade.botId,
                        pair = action.trade.pair,
                        tradeId = action.trade.tradeId,
                        mode = TradeMode.EXIT
                    )
                )
                is TradeAction.Chart -> navigator.push(AppRoute.Chart(action.trade.botId, action.trade.pair))
                else -> handler.requestAction(action)
            }
        }
    }
}
