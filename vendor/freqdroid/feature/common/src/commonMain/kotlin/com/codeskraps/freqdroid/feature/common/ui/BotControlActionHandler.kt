package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

import com.codeskraps.freqdroid.domain.datasource.BotControlDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BotControlActionState(
    val pendingAction: BotControlAction? = null,
    val actionLoading: Boolean = false,
    /** The last try's error, shown in the confirmation sheet, which stays open for a retry. */
    val actionError: String? = null,
    val actionResult: String? = null
)

class BotControlActionHandler(
    private val scope: CoroutineScope,
    private val dataSource: BotControlDataSource,
    private val onActionCompleted: suspend () -> Unit = {}
) {
    private val _state = MutableStateFlow(BotControlActionState())
    val state: StateFlow<BotControlActionState> = _state.asStateFlow()

    fun requestAction(action: BotControlAction) {
        _state.update { it.copy(pendingAction = action, actionError = null) }
    }

    fun dismissAction() {
        if (_state.value.actionLoading) return
        _state.update { it.copy(pendingAction = null, actionError = null) }
    }

    fun confirmAction() {
        val action = _state.value.pendingAction ?: return
        if (_state.value.actionLoading) return
        _state.update { it.copy(actionLoading = true, actionError = null) }
        scope.launch {
            try {
                val result = when (action) {
                    is BotControlAction.StartTrading -> dataSource.startTrading(action.botId)
                    is BotControlAction.StopTrading -> dataSource.stopTrading(action.botId)
                    is BotControlAction.Pause -> dataSource.stopBuy(action.botId)
                    is BotControlAction.ReloadConfig -> dataSource.reloadConfig(action.botId)
                    is BotControlAction.ForceExitAll -> dataSource.forceExitAll(action.botId)
                }
                _state.update { it.copy(pendingAction = null, actionLoading = false, actionResult = result) }
                onActionCompleted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(actionLoading = false, actionError = e.message ?: "Error") }
            }
        }
    }

    fun dismissResult() {
        _state.update { it.copy(actionResult = null) }
    }
}

/** The confirmation and result sheets for [handler]. Put it once in the screen's content. */
@Composable
fun BotControlSheets(handler: BotControlActionHandler) {
    val state by handler.state.collectAsState()
    state.pendingAction?.let { action ->
        val content = botControlConfirmContent(action)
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
