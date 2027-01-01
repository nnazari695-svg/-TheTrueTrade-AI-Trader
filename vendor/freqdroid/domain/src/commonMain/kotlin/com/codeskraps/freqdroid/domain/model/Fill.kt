package com.codeskraps.freqdroid.domain.model

/**
 * A single order fill on a trade. Flattened across all of a bot's trades for the Overview screen
 * fills tab.
 */
data class Fill(
    val botId: Long,
    val tradeId: Int,
    val pair: String,
    val isShort: Boolean,
    val orderId: String,
    val side: String,           // FreqTrade order side: "buy", "sell", etc.
    val amount: Double,
    val safePrice: Double,
    val orderTimestamp: Long?,
    val orderTag: String?
) {
    /** Opens or adds to the position: a buy on a long, a sell on a short. */
    val isEntry: Boolean get() = side.lowercase() == if (isShort) "sell" else "buy"
}
