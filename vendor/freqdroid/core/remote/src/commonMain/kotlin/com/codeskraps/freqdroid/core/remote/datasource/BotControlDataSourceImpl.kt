package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi

import com.codeskraps.freqdroid.core.remote.dto.ForceExitPayload
import com.codeskraps.freqdroid.domain.datasource.BotControlDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BotControlDataSourceImpl(
    private val api: FreqTradeApi,
    private val botLocalDataSource: BotLocalDataSource
) : BotControlDataSource {

    private suspend fun requireBot(botId: Long) =
        botLocalDataSource.getBotById(botId)
            ?: throw IllegalStateException("Bot not found: $botId")

    override suspend fun startTrading(botId: Long): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        api.startTrading(bot.apiUrl, bot.username, bot.password).status
    }

    override suspend fun stopTrading(botId: Long): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        api.stopTrading(bot.apiUrl, bot.username, bot.password).status
    }

    override suspend fun stopBuy(botId: Long): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        api.stopBuy(bot.apiUrl, bot.username, bot.password).status
    }

    override suspend fun reloadConfig(botId: Long): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        api.reloadConfig(bot.apiUrl, bot.username, bot.password).status
    }

    override suspend fun forceExitAll(botId: Long): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val payload = ForceExitPayload(tradeId = "all", orderType = "market")
        api.forceExit(bot.apiUrl, bot.username, bot.password, payload).result
    }
}
