package com.codeskraps.freqdroid.feature.bot

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.model.*
import com.codeskraps.freqdroid.domain.usecase.SyncNewBotTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The saved bots in memory, with both kinds. */
internal class FakeBots(vararg saved: Bot) : BotLocalDataSource {
    val all = MutableStateFlow(saved.toList())
    private fun List<Bot>.trading() = filter { it.kind == BotKind.TRADING }
    override fun observeBots(): Flow<List<Bot>> = all.map { it.trading() }
    override fun observeAllBots(): Flow<List<Bot>> = all
    override suspend fun getBots() = all.value.trading()
    override suspend fun getAllBots() = all.value
    override suspend fun getEnabledBots() = getBots().filter { it.isEnabled }
    override suspend fun getBotById(id: Long) = all.value.firstOrNull { it.id == id }
    override suspend fun existsByUrl(apiUrl: String) = all.value.any { it.apiUrl == apiUrl }
    override suspend fun insertBot(bot: Bot): Long {
        val id = (all.value.maxOfOrNull { it.id } ?: 0) + 1
        all.value += bot.copy(id = id)
        return id
    }
    override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
    override suspend fun deleteBot(id: Long) { all.value = all.value.filter { it.id != id } }
    override suspend fun hasBots() = all.value.isNotEmpty()
    override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
    override suspend fun updateBotName(id: Long, name: String) = Unit
    override suspend fun updateBot(bot: Bot) { all.value = all.value.map { if (it.id == bot.id) bot else it } }
}

/** A server that says it's [kind], or fails with [failure], or never answers ([hangs]). */
internal class FakeServer(var kind: BotKind = BotKind.TRADING) : BotStatsRemoteDataSource {
    var failure: Exception? = null
    var hangs = false
    var asked = 0
    private suspend fun answer(): BotKind {
        asked++
        if (hangs) kotlinx.coroutines.awaitCancellation()
        failure?.let { throw it }
        return kind
    }
    override suspend fun testConnection(url: String, username: String, password: String) = answer()
    override suspend fun fetchBotKind(bot: Bot) = answer()
    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo = error("unused")
    override suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats = error("unused")
    override suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo = error("unused")
    override suspend fun fetchWalletHistory(bot: Bot): WalletHistory = error("unused")
    override suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo = error("unused")
    override suspend fun fetchPairLocks(bot: Bot): List<PairLock> = error("unused")
    override suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock> = error("unused")
    override suspend fun fetchLogs(bot: Bot, limit: Int): List<LogEntry> = error("unused")
    override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int): CandleResult = error("unused")
    override suspend fun fetchPlotConfig(bot: Bot): PlotConfig? = error("unused")
    override suspend fun fetchHealth(bot: Bot): BotHealth = error("unused")
}

/** The trade sync, never run: its scope is over. */
internal fun noTradeSync(bots: BotLocalDataSource) = SyncNewBotTradesUseCase(
    SyncTradesUseCase(NoTradeRemote, NoTrades, bots),
    CoroutineScope(Job().apply { cancel() })
)

private object NoTradeRemote : TradeRemoteDataSource {
    override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage = error("unused")
    override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = error("unused")
    override suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail = error("unused")
}

internal object NoTrades : TradeLocalDataSource {
    override fun observeOpenTrades(): Flow<List<Trade>> = flowOf(emptyList())
    override fun observeClosedTrades(): Flow<List<Trade>> = error("unused")
    override suspend fun saveTrades(trades: List<Trade>) = Unit
    override suspend fun saveFills(fills: List<Fill>) = Unit
    override fun observeFills(open: Boolean): Flow<List<Fill>> = error("unused")
    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> = error("unused")
    override suspend fun deleteFillsByBotId(botId: Long) = Unit
    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) = Unit
    override suspend fun getClosedTradeCountForBot(botId: Long): Int = 0
    override suspend fun getMaxTradeIdForBot(botId: Long): Int? = null
    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? = null
    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> = emptyList()
    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> = emptyList()
    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun countClosedTradesAllBots(): Int = 0
    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> = emptySet()
    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) = Unit
}

/** Every bot's cached status is [status]; nothing else is cached. */
internal class FakeStatusCache(status: BotStatus) : BotStatsCacheLocalDataSource {
    val status = MutableStateFlow(status)
    override fun observeStatus(botId: Long) = status.map { Cached(it, 0L) }
    override suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long) = Unit
    override suspend fun deleteAllForBot(botId: Long) = Unit
    override fun observeGeneralInfo(botId: Long): Flow<Cached<BotGeneralInfoSnapshot>?> = flowOf(null)
    override suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long) = Unit
    override fun observeBalance(botId: Long): Flow<Cached<BalanceInfo>?> = flowOf(null)
    override suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long) = Unit
    override fun observeWalletHistory(botId: Long): Flow<Cached<WalletHistory>?> = flowOf(null)
    override suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long) = Unit
    override fun observePerformance(botId: Long): Flow<Cached<PerformanceStats>?> = flowOf(null)
    override suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long) = Unit
    override fun observePairlist(botId: Long): Flow<Cached<PairlistInfo>?> = flowOf(null)
    override suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long) = Unit
    override fun observePairLocks(botId: Long): Flow<Cached<List<PairLock>>?> = flowOf(null)
    override suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long) = Unit
    override fun observeStrategyParameters(botId: Long): Flow<Cached<StrategyParameters>?> = flowOf(null)
    override suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long) = Unit
    override fun observeTotalStake(botId: Long): Flow<Cached<TotalStake>?> = flowOf(null)
    override suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long) = Unit
}
