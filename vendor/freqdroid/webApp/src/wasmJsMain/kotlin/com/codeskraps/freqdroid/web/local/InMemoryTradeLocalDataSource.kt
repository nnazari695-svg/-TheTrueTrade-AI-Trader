package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class InMemoryTradeLocalDataSource : TradeLocalDataSource {
    private val trades = MutableStateFlow<List<Trade>>(emptyList())
    private val fills = MutableStateFlow<List<Fill>>(emptyList())

    override fun observeOpenTrades(): Flow<List<Trade>> =
        trades.map { list -> list.filter { it.isOpen } }

    override fun observeClosedTrades(): Flow<List<Trade>> =
        trades.map { list -> list.filter { !it.isOpen } }

    override suspend fun saveTrades(trades: List<Trade>) {
        if (trades.isEmpty()) return
        val incomingKeys = trades.map { it.botId to it.tradeId }.toSet()
        val kept = this.trades.value.filterNot { (it.botId to it.tradeId) in incomingKeys }
        this.trades.value = kept + trades
    }

    override suspend fun getClosedTradeCountForBot(botId: Long): Int =
        trades.value.count { it.botId == botId && !it.isOpen }

    override suspend fun getMaxTradeIdForBot(botId: Long): Int? =
        trades.value.filter { it.botId == botId }.maxOfOrNull { it.tradeId }

    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? =
        trades.value.firstOrNull { it.botId == botId && it.tradeId == tradeId }

    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> =
        fills.value.filter { it.botId == botId && it.tradeId == tradeId }.sortedBy { it.orderTimestamp ?: Long.MIN_VALUE }

    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> =
        trades.value.filter { it.botId == botId && it.pair == pair }

    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> =
        trades.value.filter { it.botId == botId && !it.isOpen }.drop(offset).take(limit)

    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> =
        trades.value.filter { !it.isOpen }.drop(offset).take(limit)

    override suspend fun countClosedTradesAllBots(): Int =
        trades.value.count { !it.isOpen }

    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> =
        trades.value.filter { it.botId == botId && it.isOpen }.map { it.tradeId }.toSet()

    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) {
        trades.value = trades.value.filterNot { trade ->
            trade.botId == botId && trade.isOpen && trade.tradeId !in keepTradeIds
        }
    }

    override suspend fun saveFills(fills: List<Fill>) {
        if (fills.isEmpty()) return
        val incomingKeys = fills.map { Triple(it.botId, it.tradeId, it.orderId) }.toSet()
        val kept = this.fills.value.filterNot {
            Triple(it.botId, it.tradeId, it.orderId) in incomingKeys
        }
        this.fills.value = kept + fills
    }

    override fun observeFills(open: Boolean): Flow<List<Fill>> =
        combine(trades, fills) { trades, fills ->
            val wanted = trades.filter { it.isOpen == open }.map { it.botId to it.tradeId }.toSet()
            fills.filter { (it.botId to it.tradeId) in wanted }
                .sortedWith(compareBy({ it.botId }, { it.tradeId }, { it.orderTimestamp ?: Long.MIN_VALUE }, { it.orderId }))
        }

    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> =
        fills.value
            .filter { it.botId == botId }
            .sortedByDescending { it.orderTimestamp ?: Long.MIN_VALUE }
            .take(limit)

    /** Everything from [botId]'s server: its trades and their fills. */
    suspend fun deleteByBotId(botId: Long) {
        trades.value = trades.value.filterNot { it.botId == botId }
        deleteFillsByBotId(botId)
    }

    override suspend fun deleteFillsByBotId(botId: Long) {
        fills.value = fills.value.filterNot { it.botId == botId }
    }

    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) {
        fills.value = fills.value.filterNot { it.botId == botId && it.tradeId == tradeId }
    }
}
