package com.codeskraps.freqdroid.feature.common.screens.trade

import kotlinx.serialization.Serializable

@Serializable
enum class TradeMode {
    /** User explicitly wants to open a position. */
    ENTER,
    /** User explicitly wants to close (or reduce) a position. */
    EXIT,
    /** Auto-pick: Exit if an open trade exists for the selected pair, else Enter. */
    AUTO
}
