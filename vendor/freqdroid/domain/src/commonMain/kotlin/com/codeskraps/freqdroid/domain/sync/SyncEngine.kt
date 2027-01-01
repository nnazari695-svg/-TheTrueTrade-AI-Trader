package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.datasource.BOT_EVENT_DEBOUNCE_MS
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.BotEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How soon a failed fetch is tried again, once; after that it waits its normal interval. */
val SYNC_RETRY: Duration = 5.seconds

/**
 * Owns every fetch from the bots into the cache (docs/design-sync-engine.md). While the app is in
 * the foreground it keeps each (kind, bot) at most as old as the shortest of its floor and every
 * held [focus]; in the background nothing runs, but [refresh] still works. It also opens and
 * closes the bots' websockets with the app, and lets their events bring a fetch forward.
 *
 * Screens read the cache as before; they only say what they need and how fresh.
 */
class SyncEngine(
    private val lifecycle: AppLifecycle,
    private val bots: BotLocalDataSource,
    private val fetchers: Map<SyncKind, KindFetcher>,
    private val events: BotEventSource,
    /** App-lifetime: fetches run here, so a screen leaving doesn't cancel one another caller joined. */
    private val scope: CoroutineScope,
    /** How old each kind may get with no screen asking. A kind without one is fetched only on demand. */
    private val floors: Map<SyncKind, Duration> = SYNC_FLOORS,
    /**
     * The kinds a websocket event brings forward for its bot: those a screen holds a [focus] on
     * ([nudgedBy]), and the ones that refresh on that event whatever is on screen ([triggeredBy]).
     */
    private val nudgedBy: (BotEvent) -> Set<SyncKind> = ::nudgedKinds,
    private val triggeredBy: (BotEvent) -> Set<SyncKind> = ::triggeredKinds,
    /** A close brings [closeTriggered] forward for its bot. */
    private val closedTrades: ClosedTradesGeneration? = null,
    private val closeTriggered: Set<SyncKind> = CLOSE_TRIGGERED,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private class Focus(val kind: SyncKind, val botIds: Set<Long>?, val every: Duration)

    private inner class Worker(val key: SyncKey, @Volatile var interval: Duration) {
        /** The interval changed: work out the wait again. */
        val recheck = Channel<Unit>(Channel.CONFLATED)
        val nudge = Channel<Unit>(Channel.CONFLATED)
        var job: Job? = null
    }

    private enum class Wake { Due, Recheck, Nudge }

    private val focuses = MutableStateFlow<List<Focus>>(emptyList())
    private val _status = MutableStateFlow<Map<SyncKey, SyncStatus>>(emptyMap())

    /** Last success, last error and in-flight per (kind, bot), for the pages' errors and "Updated X ago". */
    val status: StateFlow<Map<SyncKey, SyncStatus>> = _status.asStateFlow()

    private val inFlightLock = Mutex()
    private val inFlight = mutableMapOf<SyncKey, Deferred<SyncResult>>()
    private val workersLock = Mutex()
    private val workers = mutableMapOf<SyncKey, Worker>()

    init {
        // The sockets follow the app, so the two can't drift apart.
        scope.launch { lifecycle.isForeground.collect { events.setForeground(it) } }
        scope.launch {
            val enabledIds = bots.observeBots()
                .map { list -> list.filter { it.isEnabled }.map { it.id }.toSet() }
                .distinctUntilChanged()
            combine(lifecycle.isForeground, enabledIds, focuses) { foreground, ids, held ->
                if (foreground) intervals(ids, held) else emptyMap()
            }.distinctUntilChanged().collect { reconcile(it) }
        }
        scope.launch {
            events.events.collect { event ->
                val held = focuses.value
                val kinds = triggeredBy(event) + nudgedBy(event).filter { kind ->
                    held.any { it.kind == kind && (it.botIds == null || event.botId in it.botIds) }
                }
                nudge(kinds, event.botId)
            }
        }
        closedTrades?.let { generation ->
            scope.launch { generation.changes.collect { botId -> nudge(closeTriggered, botId) } }
        }
    }

    /** Brings [kinds] of [botId] forward, if they're being kept fresh (in the foreground). */
    private suspend fun nudge(kinds: Collection<SyncKind>, botId: Long) {
        if (kinds.isEmpty()) return
        workersLock.withLock { kinds.forEach { workers[SyncKey(it, botId)]?.nudge?.trySend(Unit) } }
    }

    /**
     * Keeps [kind] for [botIds] (null: every enabled bot) at most [every] old while the handle is
     * held, in the foreground.
     */
    fun focus(kind: SyncKind, botIds: Set<Long>?, every: Duration): FocusHandle {
        require(kind in fetchers) { "No fetcher for $kind" }
        val focus = Focus(kind, botIds, every)
        focuses.update { it + focus }
        return FocusHandle { focuses.update { held -> held.filterNot { it === focus } } }
    }

    /**
     * [refresh] for [kinds] of every enabled bot: the app coming back, a widget or a background
     * task, which run whether the app is in front or not.
     */
    suspend fun refreshEnabled(kinds: Collection<SyncKind>, maxAge: Duration = Duration.ZERO) {
        coroutineScope {
            bots.getEnabledBots().forEach { bot -> launch { refreshAll(kinds, bot.id, maxAge) } }
        }
    }

    /** [refresh] for several kinds of one bot at once. */
    suspend fun refreshAll(kinds: Collection<SyncKind>, botId: Long, maxAge: Duration = Duration.ZERO): Map<SyncKind, SyncResult> =
        coroutineScope { kinds.map { it to async { refresh(it, botId, maxAge) } }.associate { (k, d) -> k to d.await() } }

    /** Fetches now unless the last success is younger than [maxAge]. Joins a fetch already in flight. */
    suspend fun refresh(kind: SyncKind, botId: Long, maxAge: Duration = Duration.ZERO): SyncResult {
        require(kind in fetchers) { "No fetcher for $kind" }
        return fetch(SyncKey(kind, botId), maxAge)
    }

    private fun intervals(enabledIds: Set<Long>, held: List<Focus>): Map<SyncKey, Duration> {
        val out = mutableMapOf<SyncKey, Duration>()
        fun offer(key: SyncKey, every: Duration) {
            out[key] = out[key]?.let { minOf(it, every) } ?: every
        }
        floors.forEach { (kind, floor) ->
            if (kind in fetchers) enabledIds.forEach { offer(SyncKey(kind, it), floor) }
        }
        held.forEach { f -> (f.botIds ?: enabledIds).forEach { offer(SyncKey(f.kind, it), f.every) } }
        return out
    }

    private suspend fun reconcile(wanted: Map<SyncKey, Duration>) = workersLock.withLock {
        (workers.keys - wanted.keys).forEach { workers.remove(it)?.job?.cancel() }
        wanted.forEach { (key, every) ->
            val worker = workers[key]
            if (worker == null) {
                val created = Worker(key, every)
                workers[key] = created
                created.job = scope.launch { run(created) }
            } else if (worker.interval != every) {
                worker.interval = every
                worker.recheck.trySend(Unit)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun run(worker: Worker) {
        while (true) {
            val status = _status.value[worker.key]
            val last = status?.lastAttemptMs
            val waitMs = if (last == null) 0L else {
                val gap = if (status.failures == 1) minOf(SYNC_RETRY, worker.interval) else worker.interval
                (last + gap.inWholeMilliseconds - clock()).coerceAtLeast(0L)
            }
            val wake = select {
                worker.recheck.onReceive { Wake.Recheck }
                worker.nudge.onReceive { Wake.Nudge }
                onTimeout(waitMs) { Wake.Due }
            }
            when (wake) {
                Wake.Recheck -> continue
                Wake.Nudge -> {
                    // An entry and its fill come together: wait the burst out and fetch once.
                    delay(BOT_EVENT_DEBOUNCE_MS)
                    worker.nudge.tryReceive()
                }
                Wake.Due -> Unit
            }
            fetch(worker.key, Duration.ZERO)
        }
    }

    private suspend fun fetch(key: SyncKey, maxAge: Duration): SyncResult {
        val running = inFlightLock.withLock {
            inFlight[key] ?: run {
                val lastSuccess = _status.value[key]?.lastSuccessMs
                if (maxAge > Duration.ZERO && lastSuccess != null &&
                    clock() - lastSuccess < maxAge.inWholeMilliseconds
                ) {
                    return SyncResult.Fresh
                }
                scope.async { fetchNow(key) }.also { inFlight[key] = it }
            }
        }
        return running.await()
    }

    private suspend fun fetchNow(key: SyncKey): SyncResult {
        setStatus(key) { it.copy(inFlight = true) }
        var result: SyncResult? = null
        try {
            val bot = bots.getBotById(key.botId)
            result = if (bot == null) SyncResult.NoBot else try {
                fetchers.getValue(key.kind).fetch(bot, clock())
                SyncResult.Fetched
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SyncResult.Failed(e)
            }
            return result
        } finally {
            withContext(NonCancellable) {
                val now = clock()
                val wasFailing = (_status.value[key]?.failures ?: 0) > 0
                setStatus(key) {
                    when (val r = result) {
                        SyncResult.Fetched -> it.copy(
                            lastSuccessMs = now, lastAttemptMs = now, lastError = null, failures = 0, inFlight = false
                        )
                        is SyncResult.Failed -> it.copy(
                            lastAttemptMs = now, lastError = r.error, failures = it.failures + 1, inFlight = false
                        )
                        else -> it.copy(lastAttemptMs = now, inFlight = false)
                    }
                }
                inFlightLock.withLock { inFlight.remove(key) }
                // The bot answers again: what failed while it didn't is tried now, not after its
                // floor (closed trades wait 15 minutes, so a bot added while it was unreachable
                // had none until then). Only on the way back, so a kind that keeps failing on a
                // bot that answers isn't retried on every fetch of another.
                if (wasFailing && result == SyncResult.Fetched) {
                    val failed = _status.value
                        .filter { (k, st) -> k.botId == key.botId && k != key && st.failures > 0 }
                        .keys.map { it.kind }
                    scope.launch { nudge(failed, key.botId) }
                }
            }
        }
    }

    private fun setStatus(key: SyncKey, change: (SyncStatus) -> SyncStatus) {
        _status.update { all -> all + (key to change(all[key] ?: SyncStatus())) }
    }
}

/** Kinds that only change when a trade closes: refreshed on [ClosedTradesGeneration], plus their floor. */
val CLOSE_TRIGGERED: Set<SyncKind> = setOf(SyncKind.Performance, SyncKind.TotalStake, SyncKind.PairLocks)

/** What a websocket event refreshes whatever is on screen: the kinds that wait for it with long floors. */
fun triggeredKinds(event: BotEvent): Set<SyncKind> = when (event) {
    is BotEvent.TradesChanged -> setOf(SyncKind.OpenTrades, SyncKind.Balance)
    is BotEvent.StateChanged -> setOf(SyncKind.StrategyParams, SyncKind.PairLocks)
    is BotEvent.PairlistChanged -> setOf(SyncKind.Pairlist)
    is BotEvent.NewCandle -> emptySet()
}

/** What each websocket event may have changed (as the screens' own loops listened before). */
fun nudgedKinds(event: BotEvent): Set<SyncKind> = when (event) {
    is BotEvent.TradesChanged -> setOf(
        SyncKind.OpenTrades, SyncKind.Balance, SyncKind.General, SyncKind.Performance,
        SyncKind.TotalStake, SyncKind.WalletHistory, SyncKind.PairLocks,
    )
    is BotEvent.StateChanged -> setOf(
        SyncKind.Balance, SyncKind.General, SyncKind.Performance, SyncKind.TotalStake,
        SyncKind.WalletHistory, SyncKind.StrategyParams, SyncKind.Pairlist, SyncKind.PairLocks,
    )
    is BotEvent.PairlistChanged -> setOf(SyncKind.Pairlist)
    is BotEvent.NewCandle -> emptySet()
}
