package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind

import kotlinx.coroutines.flow.Flow

/**
 * The saved bots. "Bots" are the trading ones ([BotKind.TRADING]): [observeBots], [getBots] and
 * [getEnabledBots] leave backtest servers out, so nothing that syncs, totals or alerts sees one.
 * What needs both asks for all of them ([observeAllBots], [getAllBots]).
 */
interface BotLocalDataSource {
    fun observeBots(): Flow<List<Bot>>
    suspend fun getBots(): List<Bot>
    suspend fun getEnabledBots(): List<Bot>

    /** Trading bots and backtest servers, in one flow: a bot that changes kind is never missing from it. */
    fun observeAllBots(): Flow<List<Bot>> = observeBots()
    suspend fun getAllBots(): List<Bot> = getBots()

    suspend fun getBotById(id: Long): Bot?
    suspend fun existsByUrl(apiUrl: String): Boolean
    suspend fun insertBot(bot: Bot): Long
    suspend fun setEnabled(id: Long, enabled: Boolean)
    suspend fun deleteBot(id: Long)
    /** Whether anything is saved, a backtest server too. */
    suspend fun hasBots(): Boolean
    suspend fun updateBotOrder(orderedIds: List<Long>)
    suspend fun updateBotName(id: Long, name: String)
    suspend fun updateBot(bot: Bot)

    /**
     * Forgets everything the app copied from [id]'s server (trades, fills, stats, plot config),
     * keeping the bot and its view settings, so the next sync starts from what the bot has now.
     */
    suspend fun clearBotData(id: Long) {}
}
