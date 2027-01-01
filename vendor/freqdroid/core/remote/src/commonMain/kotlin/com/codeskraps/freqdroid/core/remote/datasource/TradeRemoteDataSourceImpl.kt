package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.util.runCatchingCancellable
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.dto.toTradeCustomData

import com.codeskraps.freqdroid.core.remote.dto.TradeDto
import com.codeskraps.freqdroid.core.remote.dto.fillsToDomain
import com.codeskraps.freqdroid.core.remote.dto.toDomain
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeCustomData
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class TradeRemoteDataSourceImpl(
    private val api: FreqTradeApi,
    private val botLocalDataSource: BotLocalDataSource
) : TradeRemoteDataSource {

    override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage = withContext(Dispatchers.Default) {
        val response = api.getTrades(bot.apiUrl, bot.username, bot.password, limit, offset)
        TradesPage(
            trades = response.trades.map { it.toDomain(bot.id) },
            fills = response.trades.flatMap { it.fillsToDomain(bot.id) },
            totalTrades = response.totalTrades
        )
    }

    override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = withContext(Dispatchers.Default) {
        coroutineScope {
            val bots = botLocalDataSource.getEnabledBots().filter { botId == null || it.id == botId }
            bots.map { bot ->
                async {
                    bot.id to runCatchingCancellable {
                        val status = api.getStatus(bot.apiUrl, bot.username, bot.password)
                        OpenTradesPage(
                            trades = status.map { dto: TradeDto -> dto.toDomain(bot.id) },
                            fills = status.flatMap { it.fillsToDomain(bot.id) }
                        )
                    }
                }
            }.associate { it.await() }
        }
    }

    override suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail = withContext(Dispatchers.Default) {
        val bot = botLocalDataSource.getBotById(botId)
            ?: throw IllegalStateException("Bot not found: $botId")
        api.getTradeDetail(bot.apiUrl, bot.username, bot.password, tradeId).toDomain()
    }

    override suspend fun fetchTradeCustomData(botId: Long, tradeId: Int): List<TradeCustomData> =
        withContext(Dispatchers.Default) {
            val bot = botLocalDataSource.getBotById(botId)
                ?: throw IllegalStateException("Bot not found: $botId")
            try {
                api.getTradeCustomData(bot.apiUrl, bot.username, bot.password, tradeId).toTradeCustomData(tradeId)
            } catch (e: BotApiException) {
                // Bots before the route (it has no API version) answer 404, as does a trade the
                // bot no longer has: either way there's nothing to show.
                if (e.statusCode == 404) emptyList() else throw e
            }
        }
}
