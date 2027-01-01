package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi

import com.codeskraps.freqdroid.core.remote.dto.ForceEnterPayload
import com.codeskraps.freqdroid.core.remote.dto.ForceExitPayload
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class TradeActionDataSourceImpl(
    private val api: FreqTradeApi,
    private val botLocalDataSource: BotLocalDataSource
) : TradeActionDataSource {

    private suspend fun requireBot(botId: Long) =
        botLocalDataSource.getBotById(botId)
            ?: throw IllegalStateException("Bot not found: $botId")

    override suspend fun forceExitLimit(botId: Long, tradeId: Int): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val payload = ForceExitPayload(tradeId = tradeId.toString(), orderType = "limit")
        api.forceExit(bot.apiUrl, bot.username, bot.password, payload).result
    }

    override suspend fun forceExitMarket(botId: Long, tradeId: Int): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val payload = ForceExitPayload(tradeId = tradeId.toString(), orderType = "market")
        api.forceExit(bot.apiUrl, bot.username, bot.password, payload).result
    }

    override suspend fun forceExitPartial(
        botId: Long,
        tradeId: Int,
        orderType: String,
        amount: Double,
        price: Double?
    ): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val payload = ForceExitPayload(
            tradeId = tradeId.toString(),
            orderType = orderType,
            amount = amount,
            price = price
        )
        api.forceExit(bot.apiUrl, bot.username, bot.password, payload).result
    }

    override suspend fun forceEnter(
        botId: Long,
        pair: String,
        side: String,
        orderType: String,
        price: Double?,
        stakeAmount: Double?,
        entryTag: String?,
        leverage: Double?
    ): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val payload = ForceEnterPayload(
            pair = pair,
            side = side,
            price = price,
            orderType = orderType.takeIf { it.isNotBlank() },
            stakeAmount = stakeAmount,
            entryTag = entryTag?.takeIf { it.isNotBlank() },
            leverage = leverage
        )
        val response = api.forceEnter(bot.apiUrl, bot.username, bot.password, payload)
        // Response is RootModel[TradeSchema | StatusMsg] — try to extract a useful message.
        val obj = response as? JsonObject
        val status = obj?.get("status")?.jsonPrimitive?.contentOrNull
        if (!status.isNullOrBlank()) return@withContext status
        val tradeId = obj?.get("trade_id")?.jsonPrimitive?.intOrNull
        val tradePair = obj?.get("pair")?.jsonPrimitive?.contentOrNull
        when {
            tradeId != null && tradePair != null -> "Trade #$tradeId opened for $tradePair"
            tradeId != null -> "Trade #$tradeId opened"
            else -> "Force entry submitted for $pair"
        }
    }

    override suspend fun reloadTrade(botId: Long, tradeId: Int) = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        api.reloadTrade(bot.apiUrl, bot.username, bot.password, tradeId)
        Unit
    }

    override suspend fun deleteTrade(botId: Long, tradeId: Int): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        val response = api.deleteTrade(bot.apiUrl, bot.username, bot.password, tradeId)
        response.resultMsg.ifEmpty { response.result }
    }

    override suspend fun cancelOpenOrder(botId: Long, tradeId: Int): String = withContext(Dispatchers.Default) {
        val bot = requireBot(botId)
        // Version is known once any show_config for this bot went through (stats sync does one).
        // Unknown means we let the bot answer; an old one returns 404/405 through checkSuccess.
        api.knownApiVersion(bot.apiUrl)?.let { version ->
            if (!version.supports(ApiFeature.CANCEL_OPEN_ORDER)) {
                throw UnsupportedApiFeatureException(ApiFeature.CANCEL_OPEN_ORDER, version)
            }
        }
        try {
            api.cancelOpenOrder(bot.apiUrl, bot.username, bot.password, tradeId)
        } catch (e: BotApiException) {
            // FreqTrade cancels first, then echoes the trade back. When the cancelled order was an
            // entry with nothing filled, the bot has already deleted the trade, so that echo fails
            // with "no active trade" (502) even though the cancel worked.
            if (e.message?.trim()?.equals("no active trade", ignoreCase = true) == true) {
                return@withContext "Open order cancelled. Nothing had filled, so the bot removed trade #$tradeId"
            }
            throw e
        }
        "Open order cancelled for trade #$tradeId"
    }
}
