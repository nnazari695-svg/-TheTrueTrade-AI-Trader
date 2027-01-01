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

data class Cached<out T>(val value: T, val fetchedAtMs: Long)

interface BotStatsCacheLocalDataSource {

    fun observeGeneralInfo(botId: Long): Flow<Cached<BotGeneralInfoSnapshot>?>
    fun observeBalance(botId: Long): Flow<Cached<BalanceInfo>?>
    fun observeWalletHistory(botId: Long): Flow<Cached<WalletHistory>?>
    fun observePerformance(botId: Long): Flow<Cached<PerformanceStats>?>
    fun observePairlist(botId: Long): Flow<Cached<PairlistInfo>?>
    fun observePairLocks(botId: Long): Flow<Cached<List<PairLock>>?>
    fun observeStrategyParameters(botId: Long): Flow<Cached<StrategyParameters>?>
    fun observeTotalStake(botId: Long): Flow<Cached<TotalStake>?>
    /** Whether the last general-info fetch reached the bot, for the Bots tab and widgets. */
    fun observeStatus(botId: Long): Flow<Cached<BotStatus>?>

    suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long)
    suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long)
    suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long)
    suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long)
    suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long)
    suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long)
    suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long)
    suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long)
    suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long)

    suspend fun deleteAllForBot(botId: Long)
}
