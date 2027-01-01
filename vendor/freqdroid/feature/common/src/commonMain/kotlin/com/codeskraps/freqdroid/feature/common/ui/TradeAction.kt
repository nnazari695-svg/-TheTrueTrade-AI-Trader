package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.Trade

sealed class TradeAction {
    data class ForceExit(val trade: Trade) : TradeAction()
    data class Reload(val trade: Trade) : TradeAction()
    data class Delete(val trade: Trade) : TradeAction()
    data class Chart(val trade: Trade) : TradeAction()
    data class CancelOpenOrder(val trade: Trade) : TradeAction()
}

/** What a confirmation sheet says: its title, the question, and the button that runs it. */
data class ConfirmContent(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val destructive: Boolean = false
)

fun actionConfirmContent(action: TradeAction): ConfirmContent = when (action) {
    is TradeAction.Reload -> ConfirmContent(
        title = "Reload Trade",
        message = "Reload trade #${action.trade.tradeId} (${action.trade.pair}) from the exchange?",
        confirmLabel = "Reload"
    )
    is TradeAction.Delete -> ConfirmContent(
        title = "Delete Trade",
        message = "Delete trade #${action.trade.tradeId} (${action.trade.pair})? This cannot be undone.",
        confirmLabel = "Delete",
        destructive = true
    )
    is TradeAction.CancelOpenOrder -> ConfirmContent(
        title = "Cancel Open Order",
        message = "Cancel the open order of trade #${action.trade.tradeId} (${action.trade.pair})? " +
            "If it is an entry order with nothing filled yet, the bot removes the trade.",
        confirmLabel = "Cancel order",
        destructive = true
    )
    is TradeAction.ForceExit, is TradeAction.Chart -> error("not a confirmed action")
}
