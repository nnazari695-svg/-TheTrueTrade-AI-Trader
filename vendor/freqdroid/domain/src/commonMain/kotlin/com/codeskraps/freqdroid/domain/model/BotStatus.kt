package com.codeskraps.freqdroid.domain.model

@kotlinx.serialization.Serializable
enum class BotStatus { ONLINE, UNAUTHORIZED, OFFLINE }

class BotAuthException(message: String) : Exception(message)

/** The bot, or a proxy in front of it, answered with an error instead of what was asked for. */
open class BotApiException(message: String, val statusCode: Int) : Exception(message)

/** The server has none of a pair's candles for the time asked for; it may have others. */
class NoCandlesException(message: String, statusCode: Int) : BotApiException(message, statusCode)
