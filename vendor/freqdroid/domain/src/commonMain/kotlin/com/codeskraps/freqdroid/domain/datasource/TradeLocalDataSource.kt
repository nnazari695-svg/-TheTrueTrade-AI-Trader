package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDurationStat
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal
import com.codeskraps.freqdroid.domain.model.durationStatsOf
import com.codeskraps.freqdroid.domain.model.feeTotalsOf

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

interface TradeLocalDataSource {
    fun observeOpenTrades(): Flow<List<Trade>>
    fun observeClosedTrades(): Flow<List<Trade>>
    /** The enabled bots' trades closed on or after [utcDate] ("yyyy-MM-dd"), for what needs only recent ones. */
    fun observeClosedTradesSince(utcDate: String): Flow<List<Trade>> =
        observeClosedTrades().map { all -> all.filter { (it.closeDate ?: "") >= utcDate } }
    suspend fun saveTrades(trades: List<Trade>)
    /** Fee and funding totals over every cached trade, per bot, direction and fee currency. */
    fun observeFeeTotals(): Flow<List<TradeFeeTotal>> =
        combine(observeOpenTrades(), observeClosedTrades()) { open, closed -> feeTotalsOf(open + closed) }
    /** How long cached closed trades lasted, per bot, direction and win / draw / loss. */
    fun observeDurationStats(): Flow<List<TradeDurationStat>> =
        observeClosedTrades().map { durationStatsOf(it) }
    /**
     * Persist [fills] into the local DB. Existing rows for the same [Fill.orderId] within a trade
     * are replaced. Fills for trades that no longer exist locally remain untouched (use
     * [deleteFillsForTrade] / [deleteFillsByBotId] to reconcile).
     */
    suspend fun saveFills(fills: List<Fill>)
    /**
     * The fills of the enabled bots' open ([open]) or closed trades, by bot and trade, each trade's
     * oldest first: what Stats → Adds / trims and the positions' add counts read.
     */
    fun observeFills(open: Boolean): Flow<List<Fill>>
    /** Returns the most recent [limit] fills for [botId], ordered by `orderTimestamp DESC`. */
    suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill>
    suspend fun deleteFillsByBotId(botId: Long)
    suspend fun deleteFillsForTrade(botId: Long, tradeId: Int)
    suspend fun getClosedTradeCountForBot(botId: Long): Int
    suspend fun getMaxTradeIdForBot(botId: Long): Int?
    /** One cached trade, without the live fields `/status` adds to open ones; null if not cached. */
    suspend fun getTrade(botId: Long, tradeId: Int): Trade?
    /** A trade's cached fills, oldest first. */
    suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill>
    suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade>
    suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade>
    suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade>
    suspend fun countClosedTradesAllBots(): Int
    suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int>
    /**
     * Deletes any local rows for [botId] still marked open whose trade IDs are not in
     * [keepTradeIds]. Used to reconcile the local DB after a successful `/status` fetch
     * so trades deleted server-side stop showing as stale opens.
     */
    suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>)
}
