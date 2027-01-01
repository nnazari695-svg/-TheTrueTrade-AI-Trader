package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.BotEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BotEventNudgesTest {

    private class Source : BotEventSource {
        val flow = MutableSharedFlow<BotEvent>(extraBufferCapacity = 16)
        override val events: SharedFlow<BotEvent> = flow
        override val connected: StateFlow<Set<Long>> = MutableStateFlow(emptySet())
        override fun setForeground(foreground: Boolean) = Unit
    }

    @Test
    fun withoutEventsItWaitsTheWholeInterval() = runTest {
        val nudges = BotEventNudges(Source(), backgroundScope) { true }
        nudges.await(15_000)
        assertEquals(15_000, currentTime)
    }

    @Test
    fun aMatchingEventCutsItShortAfterTheDebounce() = runTest {
        val source = Source()
        val nudges = BotEventNudges(source, backgroundScope) { it is BotEvent.TradesChanged && it.botId == 1L }
        runCurrent()
        var returnedAt = -1L
        launch { nudges.await(15_000); returnedAt = currentTime }
        advanceTimeBy(3_000)
        source.flow.emit(BotEvent.StateChanged(1))     // doesn't match
        source.flow.emit(BotEvent.TradesChanged(2))    // another bot
        advanceTimeBy(1_000)
        assertEquals(-1L, returnedAt)
        source.flow.emit(BotEvent.TradesChanged(1))    // the entry…
        advanceTimeBy(500)
        source.flow.emit(BotEvent.TradesChanged(1))    // …and its fill
        advanceTimeBy(BOT_EVENT_DEBOUNCE_MS)
        assertEquals(4_000 + BOT_EVENT_DEBOUNCE_MS, returnedAt)

        // The burst was one refresh: the next wait runs its full interval.
        val start = currentTime
        nudges.await(15_000)
        assertEquals(start + 15_000, currentTime)
    }

    @Test
    fun anEventDuringTheFetchCountsForTheNextWait() = runTest {
        val source = Source()
        val nudges = BotEventNudges(source, backgroundScope) { true }
        runCurrent()
        source.flow.emit(BotEvent.TradesChanged(1))   // while the loop was fetching
        runCurrent()
        nudges.await(15_000)
        assertEquals(BOT_EVENT_DEBOUNCE_MS, currentTime)
    }
}
