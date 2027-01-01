package com.codeskraps.freqdroid.domain.datasource

interface TradeActionDataSource {
    suspend fun forceExitLimit(botId: Long, tradeId: Int): String
    suspend fun forceExitMarket(botId: Long, tradeId: Int): String
    suspend fun forceExitPartial(
        botId: Long,
        tradeId: Int,
        orderType: String,
        amount: Double,
        price: Double? = null
    ): String
    suspend fun forceEnter(
        botId: Long,
        pair: String,
        side: String,
        orderType: String,
        price: Double? = null,
        stakeAmount: Double? = null,
        entryTag: String? = null,
        leverage: Double? = null
    ): String
    suspend fun reloadTrade(botId: Long, tradeId: Int)
    suspend fun deleteTrade(botId: Long, tradeId: Int): String
    /**
     * Cancels the trade's open entry/exit order. Throws [com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException]
     * when the bot is known to be older than API 2.24.
     */
    suspend fun cancelOpenOrder(botId: Long, tradeId: Int): String
}
