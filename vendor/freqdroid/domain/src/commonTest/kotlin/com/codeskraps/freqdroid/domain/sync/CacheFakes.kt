package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.WalletHistory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The cache in memory, by (bot, kind name). */
internal class FakeStatsCache : BotStatsCacheLocalDataSource {
    val store = MutableStateFlow<Map<Pair<Long, String>, Cached<Any>>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    private fun <T> observe(botId: Long, kind: String): Flow<Cached<T>?> =
        store.map { it[botId to kind] as Cached<T>? }

    private fun put(botId: Long, kind: String, value: Any, at: Long) {
        store.value = store.value + ((botId to kind) to Cached(value, at))
    }

    fun status(botId: Long) = store.value[botId to "status"]?.value

    override fun observeGeneralInfo(botId: Long) = observe<BotGeneralInfoSnapshot>(botId, "general")
    override fun observeBalance(botId: Long) = observe<BalanceInfo>(botId, "balance")
    override fun observeWalletHistory(botId: Long) = observe<WalletHistory>(botId, "wallet")
    override fun observePerformance(botId: Long) = observe<PerformanceStats>(botId, "performance")
    override fun observePairlist(botId: Long) = observe<PairlistInfo>(botId, "pairlist")
    override fun observePairLocks(botId: Long) = observe<List<PairLock>>(botId, "locks")
    override fun observeStrategyParameters(botId: Long) = observe<StrategyParameters>(botId, "params")
    override fun observeTotalStake(botId: Long) = observe<TotalStake>(botId, "stake")
    override fun observeStatus(botId: Long) = observe<BotStatus>(botId, "status")
    override suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long) = put(botId, "general", value, fetchedAtMs)
    override suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long) = put(botId, "balance", value, fetchedAtMs)
    override suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long) = put(botId, "wallet", value, fetchedAtMs)
    override suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long) = put(botId, "performance", value, fetchedAtMs)
    override suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long) = put(botId, "pairlist", value, fetchedAtMs)
    override suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long) = put(botId, "locks", value, fetchedAtMs)
    override suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long) = put(botId, "params", value, fetchedAtMs)
    override suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long) = put(botId, "stake", value, fetchedAtMs)
    override suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long) = put(botId, "status", value, fetchedAtMs)
    override suspend fun deleteAllForBot(botId: Long) {
        store.value = store.value.filterKeys { it.first != botId }
    }
}

/** Answers general info with [general], or throws [failure]. Everything else is unused. */
internal class FakeStatsRemote : BotStatsRemoteDataSource {
    var failure: Exception? = null
    var calls = 0
    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo {
        calls++
        failure?.let { throw it }
        return BotGeneralInfo(bot = bot, maxOpenTrades = 3)
    }
    override suspend fun testConnection(url: String, username: String, password: String) = error("unused")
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
