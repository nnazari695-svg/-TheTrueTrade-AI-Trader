package com.codeskraps.freqdroid.feature.common.screens.tradedetail

import com.codeskraps.freqdroid.domain.model.TradeCustomData
import com.codeskraps.freqdroid.domain.model.TradeDetail

data class TradeDetailState(
    val detail: TradeDetail? = null,
    val isLoading: Boolean = true,
    /** Why the bot's copy couldn't be fetched; with a [detail], that one is the cached copy. */
    val error: String? = null,
    /** [detail] is the cached copy: the bot's hasn't arrived, or couldn't be fetched. */
    val isCached: Boolean = false,
    /** What the strategy stored on the trade; empty when nothing, or when it couldn't be fetched. */
    val customData: List<TradeCustomData> = emptyList(),
    /** Strategy data is open; kept across trades and restarts (it can be long). */
    val strategyDataExpanded: Boolean = true,
    /** The trade was deleted from this screen, which then closes. */
    val deleted: Boolean = false
)
