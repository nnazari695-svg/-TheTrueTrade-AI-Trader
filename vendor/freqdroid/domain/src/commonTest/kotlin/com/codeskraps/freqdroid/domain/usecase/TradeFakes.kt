package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal fun trade(botId: Long, tradeId: Int, isOpen: Boolean) = Trade(
    botId = botId, tradeId = tradeId, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
    openDate = "2026-10-01 12:00:00", closeDate = if (isOpen) null else "2026-10-02 12:00:00",
    openRate = 97_000.0, closeRate = if (isOpen) null else 98_000.0, profitAbs = 1.0,
    profitRatio = 0.01, isOpen = isOpen, leverage = null, isShort = false, enterTag = null,
    exitReason = null,
)

/** Mimics FreqTrade: /trades pages closed trades by id, /status lists open trades. */
internal class FakeTradeRemote : TradeRemoteDataSource {
    val closed = mutableMapOf<Long, MutableList<Trade>>()
    val open = mutableMapOf<Long, List<Trade>>()
    val openFills = mutableMapOf<Long, List<Fill>>()
    val tradePageCalls = mutableListOf<Pair<Int, Int>>()
    var openFetchedFor: Long? = -1
    /** Thrown by [fetchTrades]: the bot can't be reached. */
    var tradesFailure: Exception? = null

    override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage {
        tradesFailure?.let { throw it }
        tradePageCalls += limit to offset
        val all = closed[bot.id].orEmpty().sortedBy { it.tradeId }
        return TradesPage(trades = all.drop(offset).take(limit), totalTrades = all.size)
    }

    override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> {
        openFetchedFor = botId
        return open.filterKeys { botId == null || it == botId }
            .mapValues { (id, trades) -> Result.success(OpenTradesPage(trades, openFills[id].orEmpty())) }
    }

    override suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail = error("unused")
}

internal class FakeTradeLocal : TradeLocalDataSource {
    val trades = MutableStateFlow<List<Trade>>(emptyList())

    override fun observeOpenTrades(): Flow<List<Trade>> = trades.map { all -> all.filter { it.isOpen } }
    override fun observeClosedTrades(): Flow<List<Trade>> = trades.map { all -> all.filter { !it.isOpen } }
    override suspend fun saveTrades(trades: List<Trade>) {
        val keys = trades.map { it.botId to it.tradeId }.toSet()
        this.trades.value = this.trades.value.filterNot { (it.botId to it.tradeId) in keys } + trades
    }
    val fills = mutableListOf<Fill>()
    override suspend fun saveFills(fills: List<Fill>) {
        val ids = fills.map { it.orderId }.toSet()
        this.fills.removeAll { it.orderId in ids }
        this.fills += fills
    }
    override fun observeFills(open: Boolean): Flow<List<Fill>> = kotlinx.coroutines.flow.flowOf(fills.toList())
    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> = emptyList()
    override suspend fun deleteFillsByBotId(botId: Long) {}
    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) {
        fills.removeAll { it.botId == botId && it.tradeId == tradeId }
    }
    override suspend fun getClosedTradeCountForBot(botId: Long): Int =
        trades.value.count { it.botId == botId && !it.isOpen }
    override suspend fun getMaxTradeIdForBot(botId: Long): Int? = null
    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? =
        trades.value.firstOrNull { it.botId == botId && it.tradeId == tradeId }
    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> =
        fills.filter { it.botId == botId && it.tradeId == tradeId }
    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> = emptyList()
    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun countClosedTradesAllBots(): Int = 0
    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> =
        trades.value.filter { it.botId == botId && it.isOpen }.map { it.tradeId }.toSet()
    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) {
        trades.value = trades.value.filterNot { it.botId == botId && it.isOpen && it.tradeId !in keepTradeIds }
    }

    fun closedIds(botId: Long) = trades.value.filter { it.botId == botId && !it.isOpen }.map { it.tradeId }.toSet()
    fun openIds(botId: Long) = trades.value.filter { it.botId == botId && it.isOpen }.map { it.tradeId }.toSet()
}

internal class FakeBotLocal(
    private val bots: List<Bot>,
    private val onClear: (Long) -> Unit = {}
) : BotLocalDataSource {
    override suspend fun clearBotData(id: Long) = onClear(id)
    override fun observeBots(): Flow<List<Bot>> = MutableStateFlow(bots)
    override suspend fun getBots(): List<Bot> = bots
    override suspend fun getEnabledBots(): List<Bot> = bots.filter { it.isEnabled }
    override suspend fun getBotById(id: Long): Bot? = bots.firstOrNull { it.id == id }
    override suspend fun existsByUrl(apiUrl: String): Boolean = false
    override suspend fun insertBot(bot: Bot): Long = error("unused")
    override suspend fun setEnabled(id: Long, enabled: Boolean) {}
    override suspend fun deleteBot(id: Long) {}
    override suspend fun hasBots(): Boolean = bots.isNotEmpty()
    override suspend fun updateBotOrder(orderedIds: List<Long>) {}
    override suspend fun updateBotName(id: Long, name: String) {}
    override suspend fun updateBot(bot: Bot) {}
}
