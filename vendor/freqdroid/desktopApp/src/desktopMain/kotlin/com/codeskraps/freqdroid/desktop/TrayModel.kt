package com.codeskraps.freqdroid.desktop

import com.codeskraps.freqdroid.domain.alerts.AlertCenter
import com.codeskraps.freqdroid.domain.alerts.AlertPrefs
import com.codeskraps.freqdroid.domain.datasource.BOT_EVENT_DEBOUNCE_MS
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** One bot's line in the tray menu. */
data class TrayBot(val id: Long, val name: String, val line: String)

/** What the tray menu shows (docs/alerts.md). */
data class TrayContent(
    /** "Today +12.30 USDT · 7 open trades"; null without bots. */
    val summary: String? = null,
    val bots: List<TrayBot> = emptyList(),
    /** A bot isn't answering: the icon gets its dot. */
    val attention: Boolean = false,
)

/**
 * The tray's numbers, from the trade cache: open trades, and what closed today (UTC, as
 * FreqTrade's daily profit). The window may be closed, when nothing keeps the cache fresh, so a
 * trade alert fetches its bot's trades here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrayModel(
    bots: BotLocalDataSource,
    trades: TradeLocalDataSource,
    private val alerts: AlertCenter,
    events: BotEventSource,
    prefs: AlertPrefs,
    engine: SyncEngine,
    scope: CoroutineScope,
) {
    private val todayUtc: Flow<String> = flow {
        while (true) {
            emit(Clock.System.now().toString().take(10))
            delay(60_000)
        }
    }.distinctUntilChanged()

    val content: StateFlow<TrayContent> = combine(
        bots.observeBots().map { list -> list.filter { it.isEnabled } },
        trades.observeOpenTrades(),
        todayUtc.flatMapLatest { trades.observeClosedTradesSince(it) },
        alerts.connected,
        combine(alerts.unreachable, prefs.enabled) { down, on -> down to on },
    ) { enabled, open, closedToday, connected, (unreachable, listening) ->
        trayContent(enabled, open, closedToday, connected, unreachable, listening)
    }.stateIn(scope, SharingStarted.Eagerly, TrayContent())

    /** The latest alerts, newest first. */
    val recent: StateFlow<List<BotAlert>> get() = alerts.recent

    init {
        // An order and its fill come together: one fetch after both. One the window's own
        // syncing just made counts.
        scope.launch {
            events.events.filterIsInstance<BotEvent.TradesChanged>().collect { event ->
                scope.launch {
                    delay(BOT_EVENT_DEBOUNCE_MS)
                    engine.refreshAll(listOf(SyncKind.OpenTrades, SyncKind.ClosedTrades), event.botId, maxAge = 5.seconds)
                }
            }
        }
    }
}

/** The tray's lines; amounts follow privacy mode ([fmtSignedMoney]). */
internal fun trayContent(
    bots: List<Bot>,
    open: List<Trade>,
    closedToday: List<Trade>,
    connected: Set<Long>,
    unreachable: Set<Long>,
    listening: Boolean,
): TrayContent {
    if (bots.isEmpty()) return TrayContent()
    val ids = bots.map { it.id }.toSet()
    val openCount = open.filter { it.isOpen && it.botId in ids }.groupingBy { it.botId }.eachCount()
    val today = closedToday.filter { it.botId in ids }
    val lines = bots.map { bot ->
        val state = when {
            bot.id in unreachable -> "not answering"
            bot.id in connected -> "live"
            // Not listening while the window is closed: say nothing rather than guess.
            else -> null
        }
        val profit = profitText(today.filter { it.botId == bot.id })
        val parts = listOfNotNull(
            state,
            "${openCount[bot.id] ?: 0} open",
            profit?.let { "$it today" },
        )
        TrayBot(bot.id, bot.name, "${bot.name} — ${parts.joinToString(" · ")}")
    }
    val totalOpen = openCount.values.sum()
    val summary = listOfNotNull(
        "Today " + (profitText(today) ?: "nothing closed"),
        "$totalOpen open ${if (totalOpen == 1) "trade" else "trades"}",
    ).joinToString(" · ")
    return TrayContent(summary, lines, attention = listening && unreachable.any { it in ids })
}

/** "+12.30 USDT", or "+12.30 USDT, -0.0004 BTC" across currencies; null when nothing closed. */
internal fun profitText(closed: List<Trade>): String? {
    if (closed.isEmpty()) return null
    return closed.groupBy { quoteOf(it.pair) }
        .entries.sortedByDescending { it.value.size }
        .joinToString(", ") { (currency, list) -> fmtSignedMoney(list.sumOf { it.profitAbs }, currency) + " $currency" }
}

private fun quoteOf(pair: String) = pair.substringAfter('/', "").substringBefore(':')
