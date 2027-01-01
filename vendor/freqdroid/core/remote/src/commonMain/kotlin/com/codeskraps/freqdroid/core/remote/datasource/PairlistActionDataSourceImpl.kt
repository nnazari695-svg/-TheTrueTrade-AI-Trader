package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.dto.BlacklistDto
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.PairlistActionDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PairlistActionDataSourceImpl(
    private val api: FreqTradeApi,
    private val botLocalDataSource: BotLocalDataSource
) : PairlistActionDataSource {

    private suspend fun requireBot(botId: Long) =
        botLocalDataSource.getBotById(botId)
            ?: throw IllegalStateException("Bot not found: $botId")

    override suspend fun addToBlacklist(botId: Long, pair: String): List<String> = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val response = api.addBlacklist(bot.apiUrl, bot.username, bot.password, listOf(pair))
        response.failureFor(pair)?.let { throw IllegalStateException(it) }
        response.blacklist
    }

    override suspend fun removeFromBlacklist(botId: Long, pair: String): List<String> = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val response = api.removeBlacklist(bot.apiUrl, bot.username, bot.password, listOf(pair))
        response.failureFor(pair)?.let { throw IllegalStateException(it) }
        response.blacklist
    }

    private fun BlacklistDto.failureFor(pair: String): String? {
        val obj = errors as? JsonObject ?: return null
        val entry = obj[pair] ?: return null
        // FreqTrade returns either {"error_msg": "..."} per pair, or a plain string in older versions.
        val nested = entry as? JsonObject
        val msg = nested?.get("error_msg")?.jsonPrimitive?.contentOrNull
            ?: entry.jsonPrimitive.contentOrNull
        return msg
    }
}
