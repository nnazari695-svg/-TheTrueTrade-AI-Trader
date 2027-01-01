package com.codeskraps.freqdroid.domain.sync

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Per bot, a counter in memory that goes up when a trade sync saves a trade that wasn't closed
 * locally before, whatever noticed the close (polling /status, the websocket, a resume sync).
 * [SyncEngine] refreshes the kinds that only change with a close ([CLOSE_TRIGGERED]) on it.
 */
class ClosedTradesGeneration {
    private val counters = MutableStateFlow<Map<Long, Int>>(emptyMap())
    private val bumped = MutableSharedFlow<Long>(extraBufferCapacity = 64)

    val generations: StateFlow<Map<Long, Int>> = counters.asStateFlow()

    /** The bot whose closed trades just grew. */
    val changes: SharedFlow<Long> = bumped.asSharedFlow()

    fun bump(botId: Long) {
        counters.update { it + (botId to (it[botId] ?: 0) + 1) }
        bumped.tryEmit(botId)
    }
}
