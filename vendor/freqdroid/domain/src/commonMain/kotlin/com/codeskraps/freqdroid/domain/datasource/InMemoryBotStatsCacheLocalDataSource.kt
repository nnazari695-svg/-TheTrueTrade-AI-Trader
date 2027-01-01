package com.codeskraps.freqdroid.domain.datasource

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The bots' figures in memory only: the web app's, and an opened backtest's. */
class InMemoryBotStatsCacheLocalDataSource : BotStatsCacheLocalDataSource {

    private data class Key(val botId: Long, val kind: String)

    private val store = MutableStateFlow<Map<Key, Cached<Any>>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    private fun <T> observe(botId: Long, kind: String): Flow<Cached<T>?> =
        store.map { it[Key(botId, kind)] as Cached<T>? }

    private fun put(botId: Long, kind: String, value: Any, fetchedAtMs: Long) {
        val key = Key(botId, kind)
        store.value = store.value.toMutableMap().apply {
            this[key] = Cached(value, fetchedAtMs)
        }
    }

    override fun observeStatus(botId: Long): Flow<Cached<BotStatus>?> = observe(botId, "status")

    override suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long) =
        put(botId, "status", value, fetchedAtMs)

    override fun observeGeneralInfo(botId: Long): Flow<Cached<BotGeneralInfoSnapshot>?> =
        observe(botId, KIND_GENERAL_INFO)

    override fun observeBalance(botId: Long): Flow<Cached<BalanceInfo>?> =
        observe(botId, KIND_BALANCE)

    override fun observeWalletHistory(botId: Long): Flow<Cached<WalletHistory>?> =
        observe(botId, KIND_WALLET_HISTORY)

    override fun observePerformance(botId: Long): Flow<Cached<PerformanceStats>?> =
        observe(botId, KIND_PERFORMANCE)

    override fun observePairlist(botId: Long): Flow<Cached<PairlistInfo>?> =
        observe(botId, KIND_PAIRLIST)

    override fun observePairLocks(botId: Long): Flow<Cached<List<PairLock>>?> =
        observe(botId, KIND_PAIR_LOCKS)

    override suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long) =
        put(botId, KIND_GENERAL_INFO, value, fetchedAtMs)

    override suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long) =
        put(botId, KIND_BALANCE, value, fetchedAtMs)

    override suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long) =
        put(botId, KIND_WALLET_HISTORY, value, fetchedAtMs)

    override suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long) =
        put(botId, KIND_PERFORMANCE, value, fetchedAtMs)

    override suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long) =
        put(botId, KIND_PAIRLIST, value, fetchedAtMs)

    override suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long) =
        put(botId, KIND_PAIR_LOCKS, value, fetchedAtMs)

    override fun observeStrategyParameters(botId: Long): Flow<Cached<StrategyParameters>?> =
        observe(botId, KIND_STRATEGY_PARAMS)

    override suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long) =
        put(botId, KIND_STRATEGY_PARAMS, value, fetchedAtMs)

    override fun observeTotalStake(botId: Long): Flow<Cached<TotalStake>?> =
        observe(botId, KIND_TOTAL_STAKE)

    override suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long) =
        put(botId, KIND_TOTAL_STAKE, value, fetchedAtMs)

    override suspend fun deleteAllForBot(botId: Long) {
        store.value = store.value.filterKeys { it.botId != botId }
    }

    private companion object {
        const val KIND_GENERAL_INFO = "general_info"
        const val KIND_BALANCE = "balance"
        const val KIND_WALLET_HISTORY = "wallet_history"
        const val KIND_PERFORMANCE = "performance"
        const val KIND_PAIRLIST = "pairlist"
        const val KIND_PAIR_LOCKS = "pair_locks"
        const val KIND_STRATEGY_PARAMS = "strategy_params"
        const val KIND_TOTAL_STAKE = "total_stake"
    }
}
