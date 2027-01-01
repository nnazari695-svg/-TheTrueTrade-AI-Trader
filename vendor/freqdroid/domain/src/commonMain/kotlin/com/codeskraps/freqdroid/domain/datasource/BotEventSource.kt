package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.BotEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Live events from the bots' websockets, while the app is in the foreground (docs/design-websocket.md).
 * Polling stays the source of truth; events only make it come sooner.
 */
interface BotEventSource {
    val events: SharedFlow<BotEvent>

    /** The bots whose socket is open right now. */
    val connected: StateFlow<Set<Long>>

    /** Opens the sockets in the foreground and closes them all in the background. */
    fun setForeground(foreground: Boolean)

    /** What the bots said that is worth telling the user (docs/alerts.md); desktop and web show them. */
    val alerts: SharedFlow<BotAlert> get() = NoAlerts

    /**
     * Keeps the sockets open in the background too, for alerts: desktop while it waits in the
     * tray. Phones never set it (they have push).
     */
    fun setBackgroundListening(listening: Boolean) = Unit
}

private val NoAlerts: SharedFlow<BotAlert> = MutableSharedFlow()

/** No sockets: web, tests, and the default for screens built without one. */
object NoBotEvents : BotEventSource {
    override val events: SharedFlow<BotEvent> = MutableSharedFlow()
    override val connected: StateFlow<Set<Long>> = MutableStateFlow(emptySet())
    override fun setForeground(foreground: Boolean) = Unit
}

/** How long a burst of events (an entry and its fill) is waited out before refreshing once. */
const val BOT_EVENT_DEBOUNCE_MS = 1_000L

/**
 * A polling loop's wait that an event can cut short: `fetch(); nudges.await(interval)`.
 * Collects in [scope] from the start, so an event that arrives during a fetch still counts.
 */
class BotEventNudges(
    source: BotEventSource,
    scope: CoroutineScope,
    matches: (BotEvent) -> Boolean
) {
    private val pending = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch { source.events.filter(matches).collect { pending.trySend(Unit) } }
    }

    /** Returns after [timeoutMs], or [BOT_EVENT_DEBOUNCE_MS] after the first matching event. */
    suspend fun await(timeoutMs: Long) {
        val nudged = withTimeoutOrNull(timeoutMs) { pending.receive() } != null
        if (nudged) {
            delay(BOT_EVENT_DEBOUNCE_MS)
            pending.tryReceive()
        }
    }
}
