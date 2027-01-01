package com.codeskraps.freqdroid.domain.model

/**
 * Something a bot said over its websocket (`/api/v1/message/ws`). Only a nudge: the screens fetch
 * what changed over REST as before, just sooner.
 */
sealed interface BotEvent {
    val botId: Long

    /** A trade opened, filled, was cancelled or closed. */
    data class TradesChanged(override val botId: Long) : BotEvent

    /** The bot started, stopped, paused, reloaded its config, or a protection locked pairs. */
    data class StateChanged(override val botId: Long) : BotEvent

    /** The pairlist changed. */
    data class PairlistChanged(override val botId: Long) : BotEvent

    /** A candle closed for [pair] on [timeframe] ("5m"). */
    data class NewCandle(override val botId: Long, val pair: String, val timeframe: String) : BotEvent
}
