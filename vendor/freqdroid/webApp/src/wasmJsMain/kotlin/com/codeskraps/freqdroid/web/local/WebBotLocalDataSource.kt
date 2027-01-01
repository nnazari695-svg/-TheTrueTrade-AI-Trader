package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.chart.subplotHeightsKey
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The web app's bots, in list order, saved in [storage] (localStorage, `freqdroid.bots`) without
 * their passwords, which go to [secrets] encrypted under `bot_password_<id>`, as the phones keep
 * them in the Keystore or Keychain. A bot whose password can't be read back (another browser
 * profile's copy of localStorage, a cleared IndexedDB, a private window) comes back with
 * [Bot.needsCredentials] and asks for it again.
 */
class WebBotLocalDataSource(
    private val storage: KeyValueStorage,
    private val secrets: WebSecretStore,
    private val settings: WebSettingsLocalDataSource,
    /** Drops a bot's trades, fills and cached stats: what came from its server. */
    private val forgetServerData: suspend (Long) -> Unit = {}
) : BotLocalDataSource {

    private var nextId: Long
    private val bots: MutableStateFlow<List<Bot>>

    init {
        val saved = storage.get(BOTS_KEY)?.let {
            try { json.decodeFromString(StoredBots.serializer(), it) } catch (_: Exception) { null }
        }
        nextId = saved?.nextId ?: 1L
        bots = MutableStateFlow(saved?.bots.orEmpty().map { it.toBot() })
    }

    override fun observeBots(): Flow<List<Bot>> = bots.map { it.trading() }.distinctUntilChanged()
    override fun observeAllBots(): Flow<List<Bot>> = bots

    override suspend fun getBots(): List<Bot> = bots.value.trading()
    override suspend fun getAllBots(): List<Bot> = bots.value
    override suspend fun getEnabledBots(): List<Bot> = getBots().filter { it.isEnabled }

    private fun List<Bot>.trading() = filter { it.kind == BotKind.TRADING }

    override suspend fun getBotById(id: Long): Bot? = bots.value.find { it.id == id }
    override suspend fun existsByUrl(apiUrl: String): Boolean = bots.value.any { it.apiUrl == apiUrl }
    override suspend fun hasBots(): Boolean = bots.value.isNotEmpty()

    override suspend fun insertBot(bot: Bot): Long {
        val id = nextId++
        secrets.put(passwordKey(id), bot.password)
        save(bots.value + bot.copy(id = id, needsCredentials = false))
        return id
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) =
        save(bots.value.map { if (it.id == id) it.copy(isEnabled = enabled) else it })

    override suspend fun deleteBot(id: Long) {
        save(bots.value.filter { it.id != id })
        secrets.remove(passwordKey(id))
        // Its view settings go with it, as on the phones.
        (ViewStateKeys.forBot(id) + subplotHeightsKey(id)).forEach { settings.remove(it) }
    }

    override suspend fun updateBotOrder(orderedIds: List<Long>) {
        val byId = bots.value.associateBy { it.id }
        // The order is of the trading bots alone: the backtest servers stay, after them.
        save(orderedIds.mapNotNull { byId[it] } + bots.value.filter { it.id !in orderedIds })
    }

    override suspend fun updateBotName(id: Long, name: String) =
        save(bots.value.map { if (it.id == id) it.copy(name = name) else it })

    override suspend fun updateBot(bot: Bot) {
        secrets.put(passwordKey(bot.id), bot.password)
        val before = getBotById(bot.id)
        val updated = bot.copy(needsCredentials = bot.password.isEmpty())
        save(bots.value.map { if (it.id == bot.id) updated else it })
        // Another URL or kind, as on the phones: the old trades and stats aren't its.
        if (before != null && (before.apiUrl != bot.apiUrl || before.kind != bot.kind)) forgetServerData(bot.id)
    }

    private fun save(list: List<Bot>) {
        bots.value = list
        storage.set(
            BOTS_KEY,
            json.encodeToString(StoredBots.serializer(), StoredBots(nextId, list.map { it.toStored() }))
        )
    }

    private fun StoredBot.toBot(): Bot {
        val password = secrets.get(passwordKey(id)).orEmpty()
        return Bot(
            id = id, name = name, apiUrl = apiUrl, username = username, password = password,
            isEnabled = isEnabled, color = color, needsCredentials = password.isEmpty(),
            kind = BotKind.fromName(kind)
        )
    }

    private fun Bot.toStored() = StoredBot(id, name, apiUrl, username, isEnabled, color, kind.name)

    @Serializable
    private data class StoredBots(val nextId: Long, val bots: List<StoredBot>)

    /** A bot as saved: everything but the password. */
    @Serializable
    private data class StoredBot(
        val id: Long,
        val name: String,
        val apiUrl: String,
        val username: String,
        val isEnabled: Boolean = true,
        val color: String? = null,
        val kind: String? = null
    )

    private companion object {
        const val BOTS_KEY = "freqdroid.bots"
        val json = Json { ignoreUnknownKeys = true }
        fun passwordKey(id: Long) = "bot_password_$id"
    }
}
