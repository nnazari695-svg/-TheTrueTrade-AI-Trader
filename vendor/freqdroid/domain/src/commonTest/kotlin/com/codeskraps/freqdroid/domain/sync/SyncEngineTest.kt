package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.datasource.BOT_EVENT_DEBOUNCE_MS
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.usecase.FakeBotLocal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SyncEngineTest {

    private class Events : BotEventSource {
        val flow = MutableSharedFlow<BotEvent>(extraBufferCapacity = 16)
        override val events: SharedFlow<BotEvent> = flow
        override val connected: StateFlow<Set<Long>> = MutableStateFlow(emptySet())
        val foreground = mutableListOf<Boolean>()
        override fun setForeground(foreground: Boolean) {
            this.foreground += foreground
        }
    }

    /** Records when each (kind, bot) was fetched; [failing] kinds throw, [gate] holds a fetch open. */
    private class Fetches(private val now: () -> Long) {
        val at = mutableMapOf<SyncKey, MutableList<Long>>()
        val failing = mutableSetOf<SyncKind>()
        var gate: CompletableDeferred<Unit>? = null

        fun fetcher(kind: SyncKind) = KindFetcher { bot, _ ->
            at.getOrPut(SyncKey(kind, bot.id)) { mutableListOf() } += now()
            gate?.await()
            if (kind in failing) error("unreachable")
        }

        fun of(kind: SyncKind, botId: Long = 1) = at[SyncKey(kind, botId)].orEmpty()
    }

    private val bots = listOf(
        Bot(id = 1, name = "a", apiUrl = "http://a", username = "u", password = "p"),
        Bot(id = 2, name = "b", apiUrl = "http://b", username = "u", password = "p"),
    )

    private class Setup(
        val engine: SyncEngine, val fetches: Fetches, val lifecycle: MutableAppLifecycle, val events: Events,
        val closed: ClosedTradesGeneration,
    )

    private fun TestScope.engine(
        foreground: Boolean = true,
        botList: List<Bot> = bots.take(1),
        floors: Map<SyncKind, kotlin.time.Duration> = mapOf(SyncKind.OpenTrades to 10.seconds, SyncKind.General to 60.seconds),
    ): Setup {
        val now = { testScheduler.currentTime }
        val fetches = Fetches(now)
        val lifecycle = MutableAppLifecycle(foreground)
        val events = Events()
        val closed = ClosedTradesGeneration()
        val engine = SyncEngine(
            lifecycle = lifecycle,
            bots = FakeBotLocal(botList),
            fetchers = listOf(SyncKind.OpenTrades, SyncKind.General, SyncKind.Performance, SyncKind.StrategyParams)
                .associateWith(fetches::fetcher),
            events = events,
            scope = backgroundScope,
            floors = floors,
            closedTrades = closed,
            clock = now,
        )
        runCurrent()
        return Setup(engine, fetches, lifecycle, events, closed)
    }

    @Test
    fun floorsRunForEveryEnabledBotAndKindsWithoutOneWait() = runTest {
        val s = engine(botList = bots + bots[0].copy(id = 3, isEnabled = false))
        advanceTimeBy(25_000)
        assertEquals(listOf(0L, 10_000, 20_000), s.fetches.of(SyncKind.OpenTrades, 1))
        assertEquals(listOf(0L, 10_000, 20_000), s.fetches.of(SyncKind.OpenTrades, 2))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General, 1))
        assertEquals(emptyList(), s.fetches.of(SyncKind.OpenTrades, 3))
        assertEquals(emptyList(), s.fetches.of(SyncKind.Performance, 1))
    }

    @Test
    fun focusPicksTheShortestIntervalAndReleasingGoesBackToTheFloor() = runTest {
        val s = engine()
        val fast = s.engine.focus(SyncKind.OpenTrades, null, 1.seconds)
        val slow = s.engine.focus(SyncKind.OpenTrades, setOf(1), 30.seconds)
        advanceTimeBy(4_500)
        assertEquals(listOf(0L, 1_000, 2_000, 3_000, 4_000), s.fetches.of(SyncKind.OpenTrades))

        fast.release()
        fast.release()
        runCurrent()
        advanceTimeBy(9_000)        // 13.5 s: the floor's 10 s since the last fetch isn't up
        assertEquals(5, s.fetches.of(SyncKind.OpenTrades).size)
        advanceTimeBy(1_000)
        assertEquals(14_000, s.fetches.of(SyncKind.OpenTrades).last())
        slow.release()
    }

    @Test
    fun aFocusOnAKindWithoutAFloorFetchesItOnlyWhileHeld() = runTest {
        val s = engine()
        val handle = s.engine.focus(SyncKind.Performance, setOf(1), 30.seconds)
        advanceTimeBy(65_000)
        assertEquals(listOf(0L, 30_000, 60_000), s.fetches.of(SyncKind.Performance))
        handle.release()
        advanceTimeBy(10.minutes.inWholeMilliseconds)
        assertEquals(3, s.fetches.of(SyncKind.Performance).size)
    }

    @Test
    fun twoCallersGetOneFetch() = runTest {
        val s = engine(foreground = false)
        val gate = CompletableDeferred<Unit>()
        s.fetches.gate = gate
        val first = async { s.engine.refresh(SyncKind.General, 1) }
        val second = async { s.engine.refresh(SyncKind.General, 1) }
        runCurrent()
        assertEquals(true, s.engine.status.value[SyncKey(SyncKind.General, 1)]?.inFlight)
        gate.complete(Unit)
        assertEquals(SyncResult.Fetched, first.await())
        assertEquals(SyncResult.Fetched, second.await())
        assertEquals(1, s.fetches.of(SyncKind.General).size)
        assertEquals(false, s.engine.status.value[SyncKey(SyncKind.General, 1)]?.inFlight)
    }

    @Test
    fun maxAgeSkipsAFreshFetch() = runTest {
        val s = engine(foreground = false)
        assertEquals(SyncResult.Fetched, s.engine.refresh(SyncKind.General, 1))
        advanceTimeBy(1_000)
        assertEquals(SyncResult.Fresh, s.engine.refresh(SyncKind.General, 1, maxAge = 30.seconds))
        assertEquals(SyncResult.Fetched, s.engine.refresh(SyncKind.General, 1, maxAge = 500.milliseconds))
        assertEquals(SyncResult.NoBot, s.engine.refresh(SyncKind.General, 99))
        assertEquals(2, s.fetches.of(SyncKind.General).size)
    }

    @Test
    fun aFailureRetriesInFiveSecondsOnceAndKeepsTheLastSuccess() = runTest {
        val s = engine()
        val key = SyncKey(SyncKind.General, 1)
        advanceTimeBy(1_000)
        s.fetches.failing += SyncKind.General
        advanceTimeBy(65_000)       // 66 s: failed at 60 s, again at 65 s
        assertEquals(listOf(0L, 60_000, 65_000), s.fetches.of(SyncKind.General))
        val failed = s.engine.status.value.getValue(key)
        assertEquals(0L, failed.lastSuccessMs)
        assertEquals(2, failed.failures)
        assertNotNull(failed.lastError)

        // Then back to its interval.
        s.fetches.failing.clear()
        advanceTimeBy(59_500)       // 125.5 s
        assertEquals(listOf(0L, 60_000, 65_000, 125_000), s.fetches.of(SyncKind.General))
        val recovered = s.engine.status.value.getValue(key)
        assertEquals(125_000L, recovered.lastSuccessMs)
        assertEquals(0, recovered.failures)
        assertNull(recovered.lastError)
    }

    @Test
    fun aBotAnsweringAgainRetriesWhatFailedInsteadOfWaitingItsFloor() = runTest {
        // A bot added while unreachable: its long-floor kind (closed trades in the app) failed.
        val s = engine(
            foreground = false,
            floors = mapOf(SyncKind.OpenTrades to 10.seconds, SyncKind.StrategyParams to 30.minutes),
        )
        s.fetches.failing += setOf(SyncKind.OpenTrades, SyncKind.StrategyParams)
        s.lifecycle.setForeground(true)
        runCurrent()
        advanceTimeBy(6_000)        // failed at 0 and retried at 5 s
        assertEquals(listOf(0L, 5_000), s.fetches.of(SyncKind.StrategyParams))

        s.fetches.failing -= SyncKind.OpenTrades
        advanceTimeBy(10_500)       // 16.5 s: open trades work at 15 s, the other is tried after the debounce
        assertEquals(listOf(0L, 5_000, 15_000 + BOT_EVENT_DEBOUNCE_MS), s.fetches.of(SyncKind.StrategyParams))

        // Still failing on a bot that answers: not tried again on every open-trades fetch.
        advanceTimeBy(60_000)
        assertEquals(3, s.fetches.of(SyncKind.StrategyParams).size)
    }

    @Test
    fun aRefreshResultCarriesTheError() = runTest {
        val s = engine(foreground = false)
        s.fetches.failing += SyncKind.General
        val result = s.engine.refresh(SyncKind.General, 1)
        assertEquals("unreachable", (result as SyncResult.Failed).error.message)
    }

    @Test
    fun anEventCutsTheWaitShortAfterTheDebounce() = runTest {
        val s = engine(botList = bots)
        advanceTimeBy(3_000)
        s.events.flow.emit(BotEvent.StateChanged(1))      // doesn't bring trades forward
        s.events.flow.emit(BotEvent.TradesChanged(1))     // the entry…
        advanceTimeBy(500)
        s.events.flow.emit(BotEvent.TradesChanged(1))     // …and its fill
        advanceTimeBy(BOT_EVENT_DEBOUNCE_MS)
        runCurrent()
        assertEquals(listOf(0L, 3_000 + BOT_EVENT_DEBOUNCE_MS), s.fetches.of(SyncKind.OpenTrades, 1))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.OpenTrades, 2))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General, 1))

        // One refresh for the burst; then the floor counts from it.
        advanceTimeBy(9_000)
        assertEquals(2, s.fetches.of(SyncKind.OpenTrades, 1).size)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(3, s.fetches.of(SyncKind.OpenTrades, 1).size)
    }

    @Test
    fun anEventBringsForwardOnlyTheKindsAScreenHolds() = runTest {
        val s = engine(botList = bots)
        val handle = s.engine.focus(SyncKind.General, setOf(1), 30.seconds)
        advanceTimeBy(3_000)
        s.events.flow.emit(BotEvent.StateChanged(1))
        s.events.flow.emit(BotEvent.StateChanged(2))
        advanceTimeBy(BOT_EVENT_DEBOUNCE_MS)
        runCurrent()
        assertEquals(listOf(0L, 3_000 + BOT_EVENT_DEBOUNCE_MS), s.fetches.of(SyncKind.General, 1))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General, 2))       // nobody looking
        assertEquals(listOf(0L), s.fetches.of(SyncKind.OpenTrades, 1))    // not a trade event
        handle.release()
    }

    @Test
    fun refreshAllFetchesEachKind() = runTest {
        val s = engine(foreground = false)
        val results = s.engine.refreshAll(listOf(SyncKind.General, SyncKind.Performance), 1)
        assertEquals(mapOf(SyncKind.General to SyncResult.Fetched, SyncKind.Performance to SyncResult.Fetched), results)
    }

    @Test
    fun aCloseRefreshesWhatDependsOnClosedTrades() = runTest {
        val s = engine(floors = mapOf(SyncKind.Performance to 15.minutes, SyncKind.General to 60.seconds))
        advanceTimeBy(5_000)
        s.closed.bump(1)
        s.closed.bump(2)                                   // another bot: none of ours
        advanceTimeBy(BOT_EVENT_DEBOUNCE_MS)
        runCurrent()
        assertEquals(listOf(0L, 5_000 + BOT_EVENT_DEBOUNCE_MS), s.fetches.of(SyncKind.Performance))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General))
        // Without another close it waits its floor.
        advanceTimeBy(15.minutes.inWholeMilliseconds - 1)
        assertEquals(2, s.fetches.of(SyncKind.Performance).size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(3, s.fetches.of(SyncKind.Performance).size)
    }

    @Test
    fun aStateChangeRefreshesTheStrategyParametersWithNoScreenOnThem() = runTest {
        val s = engine(floors = mapOf(SyncKind.StrategyParams to 30.minutes))
        advanceTimeBy(60_000)
        s.events.flow.emit(BotEvent.StateChanged(1))
        advanceTimeBy(BOT_EVENT_DEBOUNCE_MS)
        runCurrent()
        assertEquals(listOf(0L, 60_000 + BOT_EVENT_DEBOUNCE_MS), s.fetches.of(SyncKind.StrategyParams))
    }

    @Test
    fun refreshEnabledFetchesEveryEnabledBotInTheBackgroundToo() = runTest {
        val s = engine(foreground = false, botList = bots + bots[0].copy(id = 3, isEnabled = false))
        s.engine.refreshEnabled(listOf(SyncKind.General))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General, 1))
        assertEquals(listOf(0L), s.fetches.of(SyncKind.General, 2))
        assertEquals(emptyList(), s.fetches.of(SyncKind.General, 3))
    }

    @Test
    fun nothingRunsInTheBackground() = runTest {
        val s = engine(foreground = false)
        advanceTimeBy(10.minutes.inWholeMilliseconds)
        assertEquals(emptyMap(), s.fetches.at)

        s.lifecycle.setForeground(true)
        runCurrent()
        val start = currentTime
        assertEquals(listOf(start), s.fetches.of(SyncKind.OpenTrades))
        s.lifecycle.setForeground(false)
        runCurrent()
        advanceTimeBy(10.minutes.inWholeMilliseconds)
        assertEquals(listOf(start), s.fetches.of(SyncKind.OpenTrades))

        // The sockets follow the app.
        assertEquals(listOf(false, true, false), s.events.foreground)
    }
}
