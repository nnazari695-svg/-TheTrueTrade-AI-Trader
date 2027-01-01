package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.ioDispatcher
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.WalletHistory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val KIND_GENERAL_INFO = "general_info"
private const val KIND_BALANCE = "balance"
private const val KIND_WALLET_HISTORY = "wallet_history"
private const val KIND_PERFORMANCE = "performance"
private const val KIND_PAIRLIST = "pairlist"
private const val KIND_PAIR_LOCKS = "pair_locks"
private const val KIND_STRATEGY_PARAMS = "strategy_params"
private const val KIND_TOTAL_STAKE = "total_stake"
/** Also deleted by BotLocalDataSourceImpl.setEnabled. */
internal const val KIND_STATUS = "status"

private val cacheJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class BotStatsCacheLocalDataSourceImpl(
    database: FreqDroidDatabase
) : BotStatsCacheLocalDataSource {

    private val queries = database.botStatsCacheQueries

    override fun observeGeneralInfo(botId: Long): Flow<Cached<BotGeneralInfoSnapshot>?> =
        observeKind(botId, KIND_GENERAL_INFO) { cacheJson.decodeFromString<BotGeneralInfoSnapshot>(it) }

    override fun observeBalance(botId: Long): Flow<Cached<BalanceInfo>?> =
        observeKind(botId, KIND_BALANCE) { cacheJson.decodeFromString<BalanceInfo>(it) }

    override fun observeWalletHistory(botId: Long): Flow<Cached<WalletHistory>?> =
        observeKind(botId, KIND_WALLET_HISTORY) { cacheJson.decodeFromString<WalletHistory>(it) }

    override fun observePerformance(botId: Long): Flow<Cached<PerformanceStats>?> =
        observeKind(botId, KIND_PERFORMANCE) { cacheJson.decodeFromString<PerformanceStats>(it) }

    override fun observePairlist(botId: Long): Flow<Cached<PairlistInfo>?> =
        observeKind(botId, KIND_PAIRLIST) { cacheJson.decodeFromString<PairlistInfo>(it) }

    override fun observePairLocks(botId: Long): Flow<Cached<List<PairLock>>?> =
        observeKind(botId, KIND_PAIR_LOCKS) { cacheJson.decodeFromString<List<PairLock>>(it) }

    override fun observeStrategyParameters(botId: Long): Flow<Cached<StrategyParameters>?> =
        observeKind(botId, KIND_STRATEGY_PARAMS) { cacheJson.decodeFromString<StrategyParameters>(it) }

    override suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long) {
        upsert(botId, KIND_STRATEGY_PARAMS, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override fun observeTotalStake(botId: Long): Flow<Cached<TotalStake>?> =
        observeKind(botId, KIND_TOTAL_STAKE) { cacheJson.decodeFromString<TotalStake>(it) }

    override suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long) {
        upsert(botId, KIND_TOTAL_STAKE, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override fun observeStatus(botId: Long): Flow<Cached<BotStatus>?> =
        observeKind(botId, KIND_STATUS) { cacheJson.decodeFromString<BotStatus>(it) }

    override suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long) {
        upsert(botId, KIND_STATUS, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long) {
        upsert(botId, KIND_GENERAL_INFO, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long) {
        upsert(botId, KIND_BALANCE, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long) {
        upsert(botId, KIND_WALLET_HISTORY, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long) {
        upsert(botId, KIND_PERFORMANCE, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long) {
        upsert(botId, KIND_PAIRLIST, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long) {
        upsert(botId, KIND_PAIR_LOCKS, cacheJson.encodeToString(value), fetchedAtMs)
    }

    override suspend fun deleteAllForBot(botId: Long) {
        withContext(ioDispatcher) {
            queries.deleteByBotId(botId)
        }
    }

    private fun <T> observeKind(botId: Long, kind: String, decode: (String) -> T): Flow<Cached<T>?> =
        queries.selectByBotAndKind(botId, kind)
            .asFlow()
            .mapToOneOrNull(ioDispatcher)
            .map { row ->
                row ?: return@map null
                runCatching { Cached(decode(row.payload), row.fetched_at) }.getOrNull()
            }

    private suspend fun upsert(botId: Long, kind: String, payload: String, fetchedAtMs: Long) {
        withContext(ioDispatcher) {
            queries.upsert(botId, kind, payload, fetchedAtMs)
        }
    }
}
