package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeCustomData
import com.codeskraps.freqdroid.domain.model.TradeDetail

data class TradesPage(
    val trades: List<Trade>,
    val fills: List<Fill> = emptyList(),
    val totalTrades: Int
)

/** A bot's open trades from `/status`, with what their orders have filled so far. */
data class OpenTradesPage(
    val trades: List<Trade>,
    val fills: List<Fill> = emptyList()
)

interface TradeRemoteDataSource {
    suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage
    /**
     * Fetches the live open trades (and their fills) from each enabled bot, or only [botId]
     * when given. Returns a per-bot result so callers can distinguish "bot has no open trades"
     * from "bot was unreachable": only successful results are safe to reconcile against the
     * local DB.
     */
    suspend fun fetchOpenTrades(botId: Long? = null): Map<Long, Result<OpenTradesPage>>
    suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail

    /** What the strategy stored on the trade (`trade.set_custom_data`); empty when nothing or the bot is too old. */
    suspend fun fetchTradeCustomData(botId: Long, tradeId: Int): List<TradeCustomData> = emptyList()
}
