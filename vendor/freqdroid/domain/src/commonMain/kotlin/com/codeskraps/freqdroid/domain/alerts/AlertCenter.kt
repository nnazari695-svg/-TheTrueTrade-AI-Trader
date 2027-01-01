package com.codeskraps.freqdroid.domain.alerts

import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.AlertKind
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The alerts desktop and web show (docs/alerts.md): what the bots' websockets say, through
 * Settings → Alerts, plus what the app notices itself: a bot that stopped answering, and trades
 * that closed while nothing was listening (the computer asleep, the bot or the network down).
 * Phones don't create one: they have push.
 */
class AlertCenter(
    private val source: BotEventSource,
    private val bots: BotLocalDataSource,
    private val prefs: AlertPrefs,
    /**
     * Fetches [botId]'s closed trades and returns those closed after [sinceUtc]
     * ("yyyy-MM-ddTHH:mm:ss"), newest first.
     */
    private val closedSince: suspend (botId: Long, sinceUtc: String) -> List<Trade>,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val _popups = MutableSharedFlow<BotAlert>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Alerts to show now: switched on, bot not muted, not paused. */
    val popups: SharedFlow<BotAlert> = _popups.asSharedFlow()

    private val _recent = MutableStateFlow<List<BotAlert>>(emptyList())

    /** The latest alerts, newest first, paused ones too (for the tray's list). */
    val recent: StateFlow<List<BotAlert>> = _recent.asStateFlow()

    private val _unreachable = MutableStateFlow<Set<Long>>(emptySet())

    /** Bots that were connected and haven't answered for [UNREACHABLE_AFTER_MS]. */
    val unreachable: StateFlow<Set<Long>> = _unreachable.asStateFlow()

    /** The bots whose websocket is open: [BotEventSource.connected]. */
    val connected: StateFlow<Set<Long>> get() = source.connected

    /** Per bot, the last time it was certainly being listened to (epoch ms, wall clock). */
    private val heardUntil = mutableMapOf<Long, Long>()
    private val waiting = mutableMapOf<Long, Job>()
    /** Trades already told about, so a catch-up doesn't repeat them. */
    private val told = ArrayDeque<Pair<Long, Int>>()
    private val lock = Mutex()
    private var started = false

    /** Starts listening; desktop and web call it once, at start. */
    fun start() {
        if (started) return
        started = true
        scope.launch { prefs.enabled.collect { source.setBackgroundListening(it) } }
        scope.launch { source.alerts.collect { deliver(it) } }
        scope.launch {
            var before = emptySet<Long>()
            source.connected.collect { now ->
                (now - before).forEach { onConnected(it) }
                (before - now).forEach { onDisconnected(it) }
                before = now
            }
        }
        // The wall clock jumping ahead of this loop means the computer slept: an open socket may
        // not have noticed, so check what closed meanwhile.
        scope.launch {
            while (true) {
                delay(HEARTBEAT_MS)
                val now = clock()
                lock.withLock {
                    source.connected.value.forEach { botId ->
                        val since = heardUntil[botId]
                        if (since != null && now - since > GAP_MS) catchUp(botId, since)
                        heardUntil[botId] = now
                    }
                }
            }
        }
    }

    private suspend fun onConnected(botId: Long) = lock.withLock {
        waiting.remove(botId)?.cancel()
        val now = clock()
        heardUntil[botId]?.let { since -> if (now - since > GAP_MS) catchUp(botId, since) }
        heardUntil[botId] = now
        if (botId in _unreachable.value) {
            _unreachable.update { it - botId }
            deliver(BotAlert(botId, AlertKind.BACK_ONLINE, now))
        }
    }

    private suspend fun onDisconnected(botId: Long) = lock.withLock {
        heardUntil[botId] = clock()
        waiting.remove(botId)?.cancel()
        waiting[botId] = scope.launch {
            delay(UNREACHABLE_AFTER_MS)
            val bot = bots.getBotById(botId)
            // Disabled, removed, or alerts off: the socket closed on purpose.
            if (bot == null || !bot.isEnabled || !prefs.enabled.value || botId in source.connected.value) return@launch
            _unreachable.update { it + botId }
            deliver(BotAlert(botId, AlertKind.UNREACHABLE, clock()))
        }
    }

    private fun catchUp(botId: Long, since: Long) {
        scope.launch {
            val sinceUtc = Instant.fromEpochMilliseconds(since).toString().take(19)
            val closed = try {
                closedSince(botId, sinceUtc)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.d("Alerts: catch-up for bot $botId failed: ${e::class.simpleName}")
                return@launch
            }
            val missed = lock.withLock { closed.filter { (botId to it.tradeId) !in told } }
            summarise(botId, missed, clock())?.let { deliver(it) }
        }
    }

    private suspend fun deliver(alert: BotAlert) {
        if (alert.kind == AlertKind.EXIT_FILL && !alert.partial && alert.tradeId != null) {
            lock.withLock {
                told.addLast(alert.botId to alert.tradeId)
                while (told.size > TOLD_KEPT) told.removeFirst()
            }
        }
        if (!prefs.enabled.value) return
        if (alert.kind.group !in prefs.groups.value || alert.botId in prefs.mutedBots.value) return
        _recent.update { (listOf(alert) + it).take(RECENT_KEPT) }
        if (clock() < prefs.pausedUntil.value) return
        _popups.emit(alert)
    }

    companion object {
        const val HEARTBEAT_MS = 30_000L
        /** Not heard from a bot for this long: check what closed meanwhile. */
        const val GAP_MS = 2 * 60_000L
        const val UNREACHABLE_AFTER_MS = 3 * 60_000L
        const val RECENT_KEPT = 20
        private const val TOLD_KEPT = 200

        /**
         * Trades found closed after a gap: one is told about as itself, more as one summary
         * (profit added up when they share a currency).
         */
        internal fun summarise(botId: Long, missed: List<Trade>, at: Long = 0): BotAlert? = when {
            missed.isEmpty() -> null
            missed.size == 1 -> missed.single().let { trade ->
                BotAlert(
                    botId = botId,
                    kind = AlertKind.EXIT_FILL,
                    at = at,
                    pair = trade.pair,
                    tradeId = trade.tradeId,
                    isShort = trade.isShort,
                    profitRatio = trade.profitRatio,
                    profitAmount = trade.profitAbs,
                    currency = quoteOf(trade.pair),
                    rate = trade.closeRate,
                    reason = trade.exitReason,
                )
            }
            else -> {
                val currencies = missed.map { quoteOf(it.pair) }.toSet()
                BotAlert(
                    botId = botId,
                    kind = AlertKind.CATCH_UP,
                    at = at,
                    count = missed.size,
                    profitAmount = if (currencies.size == 1) missed.sumOf { it.profitAbs } else null,
                    currency = currencies.singleOrNull(),
                )
            }
        }

        /** "USDT" of "BTC/USDT" and "BTC/USDT:USDT". */
        internal fun quoteOf(pair: String): String? =
            pair.substringAfter('/', "").substringBefore(':').takeIf { it.isNotBlank() }
    }
}

/**
 * [AlertCenter]'s catch-up: syncs the bot's closed trades, then returns those closed after
 * `sinceUtc`. FreqTrade's dates are UTC "yyyy-MM-dd HH:mm:ss"; compared as text in ISO form.
 */
fun closedTradesSince(
    sync: SyncTradesUseCase,
    trades: TradeLocalDataSource,
): suspend (Long, String) -> List<Trade> = { botId, sinceUtc ->
    sync(botId)
    trades.getClosedTradesPaged(botId, limit = 100, offset = 0)
        .filter { (it.closeDate ?: "").replace(' ', 'T').take(19) > sinceUtc }
}
