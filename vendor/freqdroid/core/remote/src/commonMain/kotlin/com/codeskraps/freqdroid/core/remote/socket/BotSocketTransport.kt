package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.flow.Flow

/** What one connection attempt yields: [Opened] once the handshake succeeded, then each text frame. */
internal sealed interface SocketFrame {
    data object Opened : SocketFrame
    data class Text(val text: String) : SocketFrame
}

/**
 * Opens a bot's websocket and subscribes; [renewToken] after the last attempt didn't open. The flow completes when the server closes the socket and
 * throws when the handshake or the connection fails. Swapped for a fake in tests.
 */
internal fun interface BotSocketTransport {
    fun open(bot: Bot, renewToken: Boolean): Flow<SocketFrame>
}
