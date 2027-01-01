package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.model.AlertKind
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.BotEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** The message types the app subscribes to (FreqTrade's RPCMessageType). */
internal val SUBSCRIBED_TYPES = listOf(
    "status", "startup",
    "entry", "entry_fill", "entry_cancel",
    "exit", "exit_fill", "exit_cancel",
    "protection_trigger", "protection_trigger_global",
    "warning", "liquidation_warning", "strategy_msg",
    "whitelist", "new_candle"
)

/** `{"type":"subscribe","data":[…]}`; FreqTrade sends no reply. */
internal fun subscribeMessage(): String =
    """{"type":"subscribe","data":[${SUBSCRIBED_TYPES.joinToString(",") { "\"$it\"" }}]}"""

/** A websocket text frame as JSON, or null when it isn't an object. */
internal fun parseFrame(text: String): JsonObject? =
    runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()

/** One websocket text frame as a [BotEvent], or null for anything the app doesn't use. */
internal fun parseBotEvent(botId: Long, text: String): BotEvent? =
    parseFrame(text)?.let { parseBotEvent(botId, it) }

internal fun parseBotEvent(botId: Long, obj: JsonObject): BotEvent? {
    val type = (obj["type"] as? JsonPrimitive)?.contentOrNull ?: return null
    return when (type) {
        "entry", "entry_fill", "entry_cancel", "exit", "exit_fill", "exit_cancel" ->
            BotEvent.TradesChanged(botId)
        "status", "startup", "protection_trigger", "protection_trigger_global" ->
            BotEvent.StateChanged(botId)
        "whitelist" -> BotEvent.PairlistChanged(botId)
        // data: [pair, timeframe, candle_type]
        "new_candle" -> {
            val data = obj["data"] as? JsonArray ?: return null
            val pair = (data.getOrNull(0) as? JsonPrimitive)?.contentOrNull ?: return null
            val timeframe = (data.getOrNull(1) as? JsonPrimitive)?.contentOrNull ?: return null
            BotEvent.NewCandle(botId, pair, timeframe)
        }
        else -> null
    }
}

/** One websocket text frame as a [BotAlert], or null for anything that isn't one. */
internal fun parseBotAlert(botId: Long, text: String, at: Long = 0): BotAlert? =
    parseFrame(text)?.let { parseBotAlert(botId, it, at) }

/**
 * FreqTrade's RPC messages, fields beside "type" as its webhooks get them (checked against
 * FreqTrade 2025.x: docs/alerts.md). Entries and exits alert when they fill, not when the order is
 * placed; a lock's fields are PairLock.to_json.
 */
internal fun parseBotAlert(botId: Long, obj: JsonObject, at: Long = 0): BotAlert? {
    fun str(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    fun num(key: String) = (obj[key] as? JsonPrimitive)?.doubleOrNull
    fun bool(key: String) = (obj[key] as? JsonPrimitive)?.booleanOrNull
    val type = str("type") ?: return null
    val trade = BotAlert(
        botId = botId,
        kind = AlertKind.EXIT_FILL,
        at = at,
        pair = str("pair"),
        tradeId = (obj["trade_id"] as? JsonPrimitive)?.intOrNull,
        isShort = str("direction").equals("Short", ignoreCase = true),
        currency = str("stake_currency"),
    )
    return when (type) {
        "exit_fill" -> {
            // A closing exit carries the whole trade's result; a partial one, what it sold.
            val closing = bool("is_final_exit") ?: true
            trade.copy(
                profitRatio = if (closing) num("final_profit_ratio") ?: num("profit_ratio") else num("profit_ratio"),
                profitAmount = if (closing) num("cumulative_profit")?.takeIf { it != 0.0 } ?: num("profit_amount")
                    else num("profit_amount"),
                rate = num("close_rate") ?: num("order_rate"),
                reason = str("exit_reason"),
                partial = !closing,
            )
        }
        "entry_fill" -> trade.copy(
            kind = AlertKind.ENTRY_FILL,
            stakeAmount = num("stake_amount"),
            rate = num("open_rate") ?: num("order_rate"),
            reason = str("enter_tag"),
            // An order that adds to an open trade (DCA).
            partial = bool("sub_trade") ?: false,
        )
        "entry_cancel" -> trade.copy(kind = AlertKind.ENTRY_CANCEL, reason = str("reason"))
        "exit_cancel" -> trade.copy(kind = AlertKind.EXIT_CANCEL, reason = str("reason"))
        "protection_trigger", "protection_trigger_global" -> {
            val pair = str("pair")
            BotAlert(
                botId = botId,
                kind = if (type == "protection_trigger_global" || pair == "*") AlertKind.ALL_LOCKED else AlertKind.PAIR_LOCKED,
                at = at,
                pair = pair?.takeIf { it != "*" },
                reason = str("reason"),
                untilMs = (obj["lock_end_timestamp"] as? JsonPrimitive)?.longOrNull,
            )
        }
        "status" -> str("status")?.let { BotAlert(botId, AlertKind.STATUS, at, text = it) }
        // Every dry-run bot says so as it starts: not news.
        "warning" -> str("status")?.takeUnless { it.startsWith("Dry run is enabled") }
            ?.let { BotAlert(botId, AlertKind.WARNING, at, text = it) }
        "strategy_msg" -> (str("msg") ?: obj["msg"]?.toString())?.let { BotAlert(botId, AlertKind.STRATEGY, at, text = it) }
        "liquidation_warning" -> trade.copy(
            kind = AlertKind.LIQUIDATION,
            currency = str("quote_currency"),
            rate = num("current_rate"),
            liquidationRate = num("liquidation_price"),
        )
        else -> null
    }
}
