package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.model.DemoBot
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal const val FIRST_RETRY_MS = 2_000L
internal const val MAX_RETRY_MS = 60_000L
/** A socket that stayed open this long was healthy: the next retry starts from [FIRST_RETRY_MS]. */
internal const val HEALTHY_MS = 30_000L
/**
 * Handshakes that fail in a row before the long wait, for a bot whose socket never opened (an old
 * bot, a proxy without websockets). One that has opened is only down: it's retried as usual.
 */
internal const val FAILED_HANDSHAKES = 3
internal const val GIVE_UP_MS = 10 * 60_000L

/**
 * One websocket per enabled bot while the app is in the foreground, or always while something
 * listens for alerts (docs/design-websocket.md, docs/alerts.md). The demo bot gets none. Polling
 * covers every bot whatever happens here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BotSocketManager(
    private val botLocalDataSource: BotLocalDataSource,
    private val transport: BotSocketTransport,
    scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : BotEventSource {

    private val _events = MutableSharedFlow<BotEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val events: SharedFlow<BotEvent> = _events.asSharedFlow()

    private val _connected = MutableStateFlow<Set<Long>>(emptySet())
    override val connected: StateFlow<Set<Long>> = _connected.asStateFlow()

    private val _alerts = MutableSharedFlow<BotAlert>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val alerts: SharedFlow<BotAlert> = _alerts.asSharedFlow()

    private val foreground = MutableStateFlow(false)
    private val background = MutableStateFlow(false)
    /** Bots whose socket has opened since the app started: websockets work there. */
    private val worked = MutableStateFlow<Set<Long>>(emptySet())

    override fun setForeground(foreground: Boolean) {
        this.foreground.value = foreground
    }

    override fun setBackgroundListening(listening: Boolean) {
        background.value = listening
    }

    /** What a socket depends on; any change reconnects. */
    private data class Target(val bot: Bot) {
        override fun equals(other: Any?) = other is Target && other.bot.id == bot.id &&
            other.bot.apiUrl == bot.apiUrl && other.bot.username == bot.username && other.bot.password == bot.password
        override fun hashCode() = bot.id.hashCode()
    }

    init {
        scope.launch {
            combine(foreground, background, botLocalDataSource.observeBots()) { fg, bg, bots ->
                if (!fg && !bg) emptyList()
                else bots.filter { it.isEnabled && !it.needsCredentials && !DemoBot.isDemo(it.apiUrl) }.map(::Target)
            }
                .distinctUntilChanged()
                .collectLatest { targets ->
                    coroutineScope { targets.forEach { launch { keepOpen(it.bot) } } }
                }
        }
    }

    private suspend fun keepOpen(bot: Bot) {
        var retryMs = FIRST_RETRY_MS
        var failures = 0
        var renewToken = false
        while (true) {
            var opened: TimeMark? = null
            try {
                transport.open(bot, renewToken).collect { frame ->
                    when (frame) {
                        SocketFrame.Opened -> {
                            opened = timeSource.markNow()
                            _connected.update { it + bot.id }
                            worked.update { it + bot.id }
                        }
                        is SocketFrame.Text -> {
                            val message = parseFrame(frame.text) ?: return@collect
                            parseBotEvent(bot.id, message)?.let { _events.tryEmit(it) }
                            parseBotAlert(bot.id, message, clock())?.let { _alerts.tryEmit(it) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.d("Bot ${bot.id} socket: ${e::class.simpleName}")
            } finally {
                _connected.update { it - bot.id }
            }
            val wasOpen = opened
            // A refused token is a 403 at the handshake: log in afresh next time.
            renewToken = wasOpen == null
            if (wasOpen != null) {
                failures = 0
                if (wasOpen.elapsedNow().inWholeMilliseconds >= HEALTHY_MS) retryMs = FIRST_RETRY_MS
            } else if (bot.id !in worked.value && ++failures >= FAILED_HANDSHAKES) {
                failures = 0
                retryMs = FIRST_RETRY_MS
                delay(GIVE_UP_MS)
                continue
            }
            delay(retryMs)
            retryMs = (retryMs * 2).coerceAtMost(MAX_RETRY_MS)
        }
    }
}
