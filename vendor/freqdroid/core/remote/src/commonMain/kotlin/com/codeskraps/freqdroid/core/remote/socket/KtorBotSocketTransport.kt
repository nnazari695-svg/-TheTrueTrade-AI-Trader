package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.Bot
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.http.encodeURLParameter
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow

/** FreqTrade's `/api/v1/message/ws` (API 2.20) over the app's Ktor client. */
internal class KtorBotSocketTransport(
    private val client: HttpClient,
    private val api: FreqTradeApi
) : BotSocketTransport {

    override fun open(bot: Bot, renewToken: Boolean): Flow<SocketFrame> = channelFlow {
        val token = api.socketToken(bot.apiUrl, bot.username, bot.password, renewToken)
            ?: throw IllegalStateException("No token login, so no websocket")
        // The URL carries the token: never log it.
        client.webSocket(urlString = socketUrl(bot.apiUrl, token), request = {
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            }
        }) {
            send(Frame.Text(subscribeMessage()))
            this@channelFlow.send(SocketFrame.Opened)
            for (frame in incoming) {
                if (frame is Frame.Text) this@channelFlow.send(SocketFrame.Text(frame.readText()))
            }
        }
    }
}

/** `https://host/path` → `wss://host/path/api/v1/message/ws?token=…`. */
internal fun socketUrl(apiUrl: String, token: String): String {
    val base = apiUrl.trim().trimEnd('/')
    val ws = when {
        base.startsWith("https://", ignoreCase = true) -> "wss://" + base.substring(8)
        base.startsWith("http://", ignoreCase = true) -> "ws://" + base.substring(7)
        else -> "ws://$base"
    }
    return "$ws/api/v1/message/ws?token=${token.encodeURLParameter()}"
}
