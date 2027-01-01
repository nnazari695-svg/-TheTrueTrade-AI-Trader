package com.codeskraps.freqdroid.feature.common.screens.trade

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail

data class TradeUiState(
    // Bot/pair context
    val showBotPicker: Boolean = false,
    val bots: List<Bot> = emptyList(),
    val selectedBot: Bot? = null,
    val selectedPair: String? = null,
    val pairOptions: List<String> = emptyList(),
    // Detected open trade for the selected pair (if any)
    val openTradeForPair: Trade? = null,

    // Mode toggle
    val mode: TradeMode = TradeMode.ENTER,

    // Bot capabilities (loaded after bot is picked)
    val forceEntryEnabled: Boolean = false,
    val shortAllowed: Boolean = false,
    val tradingMode: String = "",
    val stakeCurrency: String = "",

    // Form (shared)
    val orderType: String = "market",
    val price: String = "",

    // Enter form
    val side: String = "long",
    val stakeAmount: String = "",
    val entryTag: String = "manual_freqdroid",
    val leverage: String = "",

    // Exit form (loaded when an open trade is selected)
    val tradeDetail: TradeDetail? = null,
    val amount: String = "",

    // Async/UX
    val isLoadingBots: Boolean = false,
    val isLoadingPairs: Boolean = false,
    val isLoadingTradeDetail: Boolean = false,
    val isExecuting: Boolean = false,
    val result: String? = null,
    val error: String? = null
) {
    val canEnter: Boolean get() = forceEntryEnabled
    val canExit: Boolean get() = openTradeForPair != null
}
