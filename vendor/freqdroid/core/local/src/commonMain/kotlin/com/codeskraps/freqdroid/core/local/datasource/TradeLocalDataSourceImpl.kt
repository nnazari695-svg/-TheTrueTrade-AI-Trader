package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.db.TradeOrderEntity
import com.codeskraps.freqdroid.core.local.mapper.toDomain
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDurationStat
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal
import com.codeskraps.freqdroid.domain.model.TradeOutcome
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.core.local.ioDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class TradeLocalDataSourceImpl(
    private val database: FreqDroidDatabase
) : TradeLocalDataSource {

    private val queries get() = database.tradeQueries

    /**
     * Live /status fields (current rate, total profit, stoploss distance, fee rates, open orders and their list) keyed by
     * (botId, tradeId). tradeEntity has no columns for them and they go stale within seconds
     * anyway, so they live here and are merged into [observeOpenTrades]. Empty after a restart
     * until the next /status fetch; the UI falls back to the open rate meanwhile.
     */
    private val liveFields = MutableStateFlow<Map<Pair<Long, Int>, LiveFields>>(emptyMap())

    private data class LiveFields(
        val currentRate: Double?,
        val totalProfitAbs: Double?,
        val totalProfitRatio: Double?,
        val stoplossCurrentDistRatio: Double?,
        val feeOpenRate: Double?,
        val feeCloseRate: Double?,
        val hasOpenOrders: Boolean,
        val openOrders: List<OpenOrder>
    )

    override fun observeOpenTrades(): Flow<List<Trade>> {
        val rows = queries.selectOpen()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { entities -> entities.map { it.toDomain() } }
        return combine(rows, liveFields) { trades, live ->
            if (live.isEmpty()) trades
            else trades.map { t -> live[t.botId to t.tradeId]?.let { t.withLive(it) } ?: t }
        }
    }

    private fun Trade.withLive(live: LiveFields) = copy(
        currentRate = live.currentRate,
        totalProfitAbs = live.totalProfitAbs,
        totalProfitRatio = live.totalProfitRatio,
        stoplossCurrentDistRatio = live.stoplossCurrentDistRatio,
        feeOpenRate = live.feeOpenRate,
        feeCloseRate = live.feeCloseRate,
        hasOpenOrders = live.hasOpenOrders,
        openOrders = live.openOrders
    )

    private fun rememberLiveFields(trades: List<Trade>) {
        liveFields.update { current ->
            val next = current.toMutableMap()
            trades.forEach { t ->
                val key = t.botId to t.tradeId
                // Only /status rows carry a current rate; a row that closed drops its entry.
                if (t.isOpen && t.currentRate != null) {
                    next[key] = LiveFields(
                        currentRate = t.currentRate,
                        totalProfitAbs = t.totalProfitAbs,
                        totalProfitRatio = t.totalProfitRatio,
                        stoplossCurrentDistRatio = t.stoplossCurrentDistRatio,
                        feeOpenRate = t.feeOpenRate,
                        feeCloseRate = t.feeCloseRate,
                        hasOpenOrders = t.hasOpenOrders,
                        openOrders = t.openOrders
                    )
                } else if (!t.isOpen) {
                    next.remove(key)
                }
            }
            next
        }
    }

    override fun observeClosedTrades(): Flow<List<Trade>> {
        return queries.selectClosed()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { entities -> entities.map { it.toDomain() } }
    }

    override fun observeClosedTradesSince(utcDate: String): Flow<List<Trade>> =
        queries.selectClosedSince(utcDate)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { entities -> entities.map { it.toDomain() } }

    override fun observeFeeTotals(): Flow<List<TradeFeeTotal>> =
        queries.selectFeeTotals()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows ->
                rows.map { row ->
                    TradeFeeTotal(
                        botId = row.bot_id,
                        isShort = row.is_short == 1L,
                        kind = if (row.kind == "funding") TradeFeeTotal.Kind.FUNDING else TradeFeeTotal.Kind.FEE,
                        currency = row.currency,
                        amount = row.total
                    )
                }
            }

    override fun observeDurationStats(): Flow<List<TradeDurationStat>> =
        queries.selectDurationStats()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows ->
                rows.map { row ->
                    TradeDurationStat(
                        botId = row.bot_id,
                        isShort = row.is_short == 1L,
                        outcome = when (row.outcome) {
                            "win" -> TradeOutcome.WIN
                            "loss" -> TradeOutcome.LOSS
                            else -> TradeOutcome.DRAW
                        },
                        count = row.trade_count.toInt(),
                        totalSeconds = row.total_seconds
                    )
                }
            }

    override suspend fun saveTrades(trades: List<Trade>) {
        rememberLiveFields(trades)
        database.transaction {
            trades.forEach { trade ->
                queries.insertOrReplace(
                    bot_id = trade.botId,
                    trade_id = trade.tradeId.toLong(),
                    pair = trade.pair,
                    stake_amount = trade.stakeAmount,
                    amount = trade.amount,
                    open_date = trade.openDate,
                    close_date = trade.closeDate,
                    open_rate = trade.openRate,
                    close_rate = trade.closeRate,
                    profit_abs = trade.profitAbs,
                    profit_ratio = trade.profitRatio,
                    is_open = if (trade.isOpen) 1L else 0L,
                    leverage = trade.leverage,
                    is_short = if (trade.isShort) 1L else 0L,
                    enter_tag = trade.enterTag,
                    exit_reason = trade.exitReason,
                    fee_open_cost = trade.feeOpenCost,
                    fee_open_currency = trade.feeOpenCurrency,
                    fee_close_cost = trade.feeCloseCost,
                    fee_close_currency = trade.feeCloseCurrency,
                    funding_fees = trade.fundingFees,
                    max_rate = trade.maxRate,
                    min_rate = trade.minRate
                )
            }
        }
    }

    override suspend fun getClosedTradeCountForBot(botId: Long): Int = withContext(ioDispatcher) {
        queries.countClosedByBotId(botId).executeAsOne().toInt()
    }

    override suspend fun getMaxTradeIdForBot(botId: Long): Int? = withContext(ioDispatcher) {
        queries.selectMaxTradeIdForBot(botId).executeAsOneOrNull()?.MAX?.toInt()
    }

    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> =
        withContext(ioDispatcher) {
            queries.selectByBotAndPair(botId, pair).executeAsList().map { it.toDomain() }
        }

    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> =
        withContext(ioDispatcher) {
            queries.selectClosedByBotPaged(botId, limit.toLong(), offset.toLong())
                .executeAsList()
                .map { it.toDomain() }
        }

    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> =
        withContext(ioDispatcher) {
            queries.selectClosedAllBotsPaged(limit.toLong(), offset.toLong())
                .executeAsList()
                .map { it.toDomain() }
        }

    override suspend fun countClosedTradesAllBots(): Int = withContext(ioDispatcher) {
        queries.countClosedAllBots().executeAsOne().toInt()
    }

    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> = withContext(ioDispatcher) {
        queries.selectOpenTradeIdsForBot(botId).executeAsList().map { it.toInt() }.toSet()
    }

    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) {
        liveFields.update { live ->
            live.filterKeys { (bot, trade) -> bot != botId || trade in keepTradeIds }
        }
        withContext(ioDispatcher) {
            if (keepTradeIds.isEmpty()) {
                queries.deleteAllOpenForBot(botId)
            } else {
                queries.deleteStaleOpenForBot(botId, keepTradeIds.map { it.toLong() })
            }
        }
    }

    override suspend fun saveFills(fills: List<Fill>) {
        if (fills.isEmpty()) return
        database.transaction {
            fills.forEach { fill ->
                queries.insertOrReplaceOrder(
                    bot_id = fill.botId,
                    trade_id = fill.tradeId.toLong(),
                    order_id = fill.orderId,
                    pair = fill.pair,
                    is_short = if (fill.isShort) 1L else 0L,
                    side = fill.side,
                    amount = fill.amount,
                    safe_price = fill.safePrice,
                    order_timestamp = fill.orderTimestamp,
                    order_tag = fill.orderTag
                )
            }
        }
    }

    override fun observeFills(open: Boolean): Flow<List<Fill>> =
        queries.selectOrdersOfTrades(if (open) 1L else 0L)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toFill() } }

    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> =
        withContext(ioDispatcher) {
            queries.selectRecentOrdersForBot(botId, limit.toLong()).executeAsList().map { it.toFill() }
        }

    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> =
        withContext(ioDispatcher) {
            queries.selectOrdersForTrade(botId, tradeId.toLong()).executeAsList().map { it.toFill() }
        }

    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? =
        withContext(ioDispatcher) {
            queries.selectByBotAndTradeId(botId, tradeId.toLong()).executeAsOneOrNull()?.toDomain()
        }

    private fun TradeOrderEntity.toFill() = Fill(
        botId = bot_id,
        tradeId = trade_id.toInt(),
        pair = pair,
        isShort = is_short == 1L,
        orderId = order_id,
        side = side,
        amount = amount,
        safePrice = safe_price,
        orderTimestamp = order_timestamp,
        orderTag = order_tag
    )

    override suspend fun deleteFillsByBotId(botId: Long) {
        withContext(ioDispatcher) {
            queries.deleteOrdersByBotId(botId)
        }
    }

    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) {
        withContext(ioDispatcher) {
            queries.deleteOrdersForTrade(botId, tradeId.toLong())
        }
    }
}
