package com.codeskraps.freqdroid.core.local.datasource

import com.codeskraps.freqdroid.core.local.mapper.toDomain

import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.codeskraps.freqdroid.core.local.db.BotEntity
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.ioDispatcher
import com.codeskraps.freqdroid.domain.chart.subplotHeightsKey
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Bot rows live in SQLite; their passwords live in the platform SecureStore
 * ([BotCredentials]), keyed by bot id.
 */
class BotLocalDataSourceImpl(
    private val database: FreqDroidDatabase,
    private val credentials: BotCredentials
) : BotLocalDataSource {

    private val queries get() = database.botQueries

    override fun observeBots(): Flow<List<Bot>> = observe(queries.selectTrading())

    override fun observeAllBots(): Flow<List<Bot>> = observe(queries.selectAll())

    private fun observe(query: Query<BotEntity>): Flow<List<Bot>> {
        return query
            .asFlow()
            .mapToList(ioDispatcher)
            .map { entities -> entities.map { it.toDomain(credentials) } }
            // Keystore/Keychain reads stay off the collector's (often main) thread.
            .flowOn(ioDispatcher)
    }

    override suspend fun getBots(): List<Bot> {
        return queries.selectTrading().executeAsList().map { it.toDomain(credentials) }
    }

    override suspend fun getAllBots(): List<Bot> {
        return queries.selectAll().executeAsList().map { it.toDomain(credentials) }
    }

    override suspend fun getEnabledBots(): List<Bot> {
        return queries.selectEnabled().executeAsList().map { it.toDomain(credentials) }
    }

    override suspend fun getBotById(id: Long): Bot? {
        return queries.selectById(id).executeAsOneOrNull()?.toDomain(credentials)
    }

    override suspend fun existsByUrl(apiUrl: String): Boolean {
        return queries.existsByUrl(apiUrl).executeAsOne() > 0
    }

    override suspend fun insertBot(bot: Bot): Long {
        // If the secret can't be stored, the insert rolls back with it.
        return database.transactionWithResult {
            queries.insert(
                name = bot.name,
                api_url = bot.apiUrl,
                username = bot.username,
                color = bot.color,
                kind = bot.kind.name
            )
            val id = database.botQueries.lastInsertRowId().executeAsOne()
            credentials.write(id, bot.password)
            id
        }
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        database.transaction {
            queries.setEnabled(is_enabled = if (enabled) 1L else 0L, id = id)
            // A disabled bot's status is unknown until it's checked again.
            if (!enabled) database.botStatsCacheQueries.deleteByBotAndKind(id, KIND_STATUS)
        }
    }

    override suspend fun deleteBot(id: Long) {
        database.transaction {
            database.tradeQueries.deleteByBotId(id)
            database.tradeQueries.deleteOrdersByBotId(id)
            database.botStatsCacheQueries.deleteByBotId(id)
            database.plotConfigQueries.deleteByBotId(id)
            database.plotConfigQueries.deleteChartPlotByBotId(id)
            database.settingsQueries.deleteByKey(subplotHeightsKey(id))
            ViewStateKeys.forBot(id).forEach { database.settingsQueries.deleteByKey(it) }
            queries.deleteById(id)
        }
        // After the commit: a failure here leaves an orphaned secret, not a half-deleted bot.
        runCatching { credentials.delete(id) }
    }

    override suspend fun clearBotData(id: Long) {
        database.transaction {
            deleteServerData(id)
            database.plotConfigQueries.deleteByBotId(id)
            database.plotConfigQueries.deleteChartPlotByBotId(id)
        }
    }

    /** Trades, fills and cached stats: what came from the bot's server. Call in a transaction. */
    private fun deleteServerData(id: Long) {
        database.tradeQueries.deleteByBotId(id)
        database.tradeQueries.deleteOrdersByBotId(id)
        database.botStatsCacheQueries.deleteByBotId(id)
    }

    override suspend fun hasBots(): Boolean {
        return queries.count().executeAsOne() > 0
    }

    override suspend fun updateBotOrder(orderedIds: List<Long>) {
        database.transaction {
            orderedIds.forEachIndexed { index, id ->
                queries.updateSortOrder(sort_order = index.toLong(), id = id)
            }
        }
    }

    override suspend fun updateBotName(id: Long, name: String) {
        queries.updateName(name = name, id = id)
    }

    override suspend fun updateBot(bot: Bot) {
        database.transaction {
            val existing = queries.selectById(bot.id).executeAsOneOrNull()
            if (existing != null && (existing.api_url != bot.apiUrl || existing.kind != bot.kind.name)) {
                // Another URL, or now a backtest server (or no longer one): the old trades and stats aren't its
                deleteServerData(bot.id)
            }
            queries.update(
                name = bot.name,
                api_url = bot.apiUrl,
                username = bot.username,
                color = bot.color,
                kind = bot.kind.name,
                id = bot.id
            )
            // Last, so a failed write rolls the row back too. The update above
            // also makes observeBots re-read the (new) password.
            credentials.write(bot.id, bot.password)
        }
    }
}
