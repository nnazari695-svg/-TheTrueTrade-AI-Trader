package com.codeskraps.freqdroid.feature.dashboard.pairs

import com.codeskraps.freqdroid.domain.util.runCatchingCancellable
import com.codeskraps.freqdroid.domain.datasource.BotEventNudges
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.model.BotEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.openOrders
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.seconds
import com.codeskraps.freqdroid.feature.common.sort.DefaultSorts
import com.codeskraps.freqdroid.feature.common.sort.ListSort
import com.codeskraps.freqdroid.feature.common.sort.ListSortStore
import com.codeskraps.freqdroid.feature.common.sort.OrderSortField
import com.codeskraps.freqdroid.feature.common.sort.PositionSortField
import com.codeskraps.freqdroid.feature.common.sort.orderComparator
import com.codeskraps.freqdroid.feature.common.sort.sortComparator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val TRADES_SYNC_INTERVAL = 15.seconds
private val PAIRLIST_SYNC_INTERVAL = 60.seconds

/** A bot as the Pairs tab shows it: no URL or credentials. [color]: "#RRGGBB", null for primary. */
data class PairBot(val id: Long, val name: String, val color: String? = null)

/** One bot's whitelist and locks, from the stats cache. [loaded]: the cache has its pairlist. */
data class BotPairs(
    val bot: PairBot,
    val whitelist: List<String>,
    val locks: List<PairLock>,
    val loaded: Boolean
)

data class PairsState(
    val bots: List<PairBot> = emptyList(),
    val botPairs: List<BotPairs> = emptyList(),
    val openTrades: List<Trade> = emptyList(),
    /** Bot id → pair → last candle close, fetched while the tab shows (not cached). */
    val prices: Map<Long, Map<String, Double>> = emptyMap(),
    /** The Bot screen's Positions and Open Orders orders, for the positions and waiting entries. */
    val positionSort: ListSort<PositionSortField> = DefaultSorts.positions,
    val orderSort: ListSort<OrderSortField> = DefaultSorts.orders,
    /** Nothing cached yet and the first fetch hasn't finished. */
    val isLoading: Boolean = true,
    /** Every bot's open trades and pairlist are in (or failed), so the first row is the one that stays first. */
    val isSettled: Boolean = false
)

/**
 * The Pairs tab: every enabled bot's whitelist and the pairs it has open trades on, from the
 * stats cache the Bot screen also fills, refreshed while the tab is showing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PairsViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val remote: BotStatsRemoteDataSource,
    sorts: ListSortStore,
    private val engine: SyncEngine,
    botEvents: BotEventSource = NoBotEvents
) : ViewModel() {

    // Last prices aren't cached, so this page fetches them itself, sooner on a pairlist change.
    private val pricesNudges = BotEventNudges(botEvents, viewModelScope) {
        it is BotEvent.PairlistChanged || it is BotEvent.StateChanged
    }

    private val _state = MutableStateFlow(PairsState())
    val state: StateFlow<PairsState> = _state.asStateFlow()

    private val fetchedOnce = MutableStateFlow(false)
    private val prices = MutableStateFlow<Map<Long, Map<String, Double>>>(emptyMap())
    private val focuses = mutableListOf<FocusHandle>()
    private var pricesJob: Job? = null

    init {
        val enabledBots = botLocalDataSource.observeBots()
            .map { bots ->
                bots.filter { it.isEnabled }
                    .sortedWith(compareBy({ it.sortOrder }, { it.id }))
                    .map { PairBot(it.id, it.name, it.color) }
            }
            .distinctUntilChanged()

        viewModelScope.launch {
            enabledBots.flatMapLatest { bots ->
                val perBot = bots.map { bot ->
                    combine(cache.observePairlist(bot.id), cache.observePairLocks(bot.id)) { pairlist, locks ->
                        BotPairs(
                            bot = bot,
                            whitelist = pairlist?.value?.whitelist.orEmpty(),
                            locks = locks?.value.orEmpty(),
                            loaded = pairlist != null
                        )
                    }
                }
                val pairsFlow = if (perBot.isEmpty()) flowOf(emptyList()) else combine(perBot) { it.toList() }
                val sortFlow = combine(sorts.positions, sorts.orders) { p, o -> p to o }
                val settledFlow = engine.status.map { status ->
                    bots.all { bot ->
                        listOf(SyncKind.OpenTrades, SyncKind.Pairlist).all { status[SyncKey(it, bot.id)]?.lastAttemptMs != null }
                    }
                }.distinctUntilChanged()
                val progressFlow = combine(fetchedOnce, settledFlow) { fetched, settled -> fetched to settled }
                combine(pairsFlow, tradeLocalDataSource.observeOpenTrades(), prices, progressFlow, sortFlow) { botPairs, open, prices, (fetched, settled), sort ->
                    PairsState(
                        bots = bots,
                        botPairs = botPairs,
                        openTrades = open,
                        prices = prices,
                        positionSort = sort.first,
                        orderSort = sort.second,
                        isLoading = bots.isNotEmpty() && botPairs.none { it.loaded } && !fetched,
                        isSettled = settled
                    )
                }
            }.collect { _state.value = it }
        }
    }

    fun startAutoSync() {
        if (focuses.isEmpty()) {
            focuses += engine.focus(SyncKind.OpenTrades, null, TRADES_SYNC_INTERVAL)
            focuses += engine.focus(SyncKind.Pairlist, null, PAIRLIST_SYNC_INTERVAL)
            // Locks need no focus: the engine refreshes them every 60 s, on a close and on StateChanged.
        }
        if (pricesJob?.isActive != true) {
            pricesJob = viewModelScope.launch {
                while (true) {
                    refreshPrices()
                    fetchedOnce.value = true
                    pricesNudges.await(PAIRLIST_SYNC_INTERVAL.inWholeMilliseconds)
                }
            }
        }
    }

    fun stopAutoSync() {
        focuses.forEach { it.release() }
        focuses.clear()
        pricesJob?.cancel()
        pricesJob = null
    }

    /**
     * The last price of each pair an enabled bot has no open trade on (those show the trade's
     * live rate), after bringing its whitelist up to date (the engine skips a fresh one).
     */
    private suspend fun refreshPrices() {
        val bots = botLocalDataSource.getEnabledBots()
        coroutineScope {
            bots.map { bot -> async { refreshBot(bot) } }.awaitAll()
        }
    }

    private suspend fun refreshBot(bot: Bot) {
        engine.refresh(SyncKind.Pairlist, bot.id, maxAge = PAIRLIST_SYNC_INTERVAL)
        val whitelist = cache.observePairlist(bot.id).first()?.value?.whitelist.orEmpty()
        val tradedPairs = _state.value.openTrades
            .filter { it.botId == bot.id && it.currentRate != null }
            .map { it.pair }.toSet()
        val botPrices = runCatchingCancellable { remote.fetchLastPrices(bot, whitelist - tradedPairs) }.getOrNull()
        if (!botPrices.isNullOrEmpty()) {
            prices.update { it + (bot.id to (it[bot.id].orEmpty() + botPrices)) }
        }
    }
}

/** A pair one bot trades, as a row on the Pairs tab. */
data class PairRow(
    val pair: String,
    val bot: PairBot,
    val openTrades: List<Trade>,
    val isLocked: Boolean,
    /** The open trade's live rate, else the last candle close; null until fetched. */
    val price: Double? = null
) {
    val key: String get() = "${bot.id}:$pair"
    val hasOpenTrade: Boolean get() = openTrades.isNotEmpty()

    /** A filled open trade, not only an entry order waiting to fill. */
    val hasPosition: Boolean get() = openTrades.any { !it.isPendingEntry }

    /**
     * Where the row's group goes: positions, then pairs with only open orders, then the rest,
     * then locked pairs with no open trade.
     */
    val group: Int get() = when {
        hasPosition -> 0
        hasOpenTrade -> 1
        isLocked -> 3
        else -> 2
    }
    val profitAbs: Double get() = openTrades.sumOf { it.profitAbs }

    /**
     * The resting order closest to filling (an entry waiting, a DCA add, a limit exit; stoploss
     * orders left out), as Open Orders sorts them. Null with no resting order that has a live rate.
     */
    val closestOrder: OpenOrder?
        get() = openTrades.openOrders().firstOrNull { it.distanceRatio != null }

    /** How far the price has to move for [closestOrder] to fill, as a ratio of the current rate. */
    val distanceToFill: Double? get() = closestOrder?.distanceRatio

    /** One trade's own ratio; several trades' profit over their stake. */
    val profitPct: Double
        get() = when (openTrades.size) {
            0 -> 0.0
            1 -> openTrades.single().profitRatio * 100.0
            else -> openTrades.sumOf { it.stakeAmount }.takeIf { it > 0.0 }
                ?.let { profitAbs / it * 100.0 } ?: 0.0
        }
}

/**
 * The rows for [botId] (null for every bot) whose pair matches [query]: one row per bot and pair,
 * from each bot's open-trade pairs and whitelist, so a pair two bots trade shows twice. Rows with
 * a position come first, in [positionSort] (the Bot screen's Positions order), then those with
 * only an open entry order, in [orderSort] (its Open Orders order), then the rest, then locked
 * pairs with no open trade ([PairRow.group]), A to Z. Ties go by pair, then in the bots' order.
 * The query ignores case and the `/` and `:` separators, so "btcusdt" finds BTC/USDT.
 */
fun buildPairRows(
    botPairs: List<BotPairs>,
    openTrades: List<Trade>,
    botId: Long?,
    query: String,
    prices: Map<Long, Map<String, Double>> = emptyMap(),
    positionSort: ListSort<PositionSortField> = DefaultSorts.positions,
    orderSort: ListSort<OrderSortField> = DefaultSorts.orders
): List<PairRow> {
    val needle = query.normalizedPair()
    val rows = botPairs
        .withIndex()
        .filter { (_, bp) -> botId == null || bp.bot.id == botId }
        .flatMap { (botIndex, bp) ->
            val botTrades = openTrades.filter { it.botId == bp.bot.id }
            val lockedPairs = bp.locks.filter { it.active }.map { it.pair }.toSet()
            (botTrades.map { it.pair } + bp.whitelist).distinct()
                .filter { needle.isEmpty() || needle in it.normalizedPair() }
                .map { pair ->
                    val trades = botTrades.filter { it.pair == pair }
                    val price = trades.firstNotNullOfOrNull { it.currentRate } ?: prices[bp.bot.id]?.get(pair)
                    botIndex to PairRow(pair, bp.bot, trades, pair in lockedPairs, price)
                }
        }
    val positions = positionRowComparator(positionSort)
    val orders = orderRowComparator(orderSort)
    return rows
        .sortedWith(
            compareBy<Pair<Int, PairRow>> { it.second.group }
                .then { (_, a), (_, b) ->
                    when (a.group) {
                        0 -> positions.compare(a, b)
                        1 -> orders.compare(a, b)
                        else -> 0
                    }
                }
                .thenBy { it.second.pair }
                .thenBy { it.first }
        )
        .map { it.second }
}

/** Rows with a position, as Positions sorts trades; a row of several trades by their sums. */
private fun positionRowComparator(sort: ListSort<PositionSortField>): Comparator<PairRow> = when (sort.field) {
    PositionSortField.OPENED -> sortComparator(sort.descending) { row -> row.openTrades.minOfOrNull { it.openDate } }
    PositionSortField.PROFIT_PCT -> sortComparator(sort.descending) { it.profitPct }
    PositionSortField.PROFIT -> sortComparator(sort.descending) { it.profitAbs }
    PositionSortField.STAKE -> sortComparator(sort.descending) { row -> row.openTrades.sumOf { it.stakeAmount } }
    PositionSortField.PAIR -> sortComparator(sort.descending) { it.pair }
    // Trade ids are per bot; a row of several trades by its first.
    PositionSortField.ID -> sortComparator(sort.descending) { row -> row.openTrades.minOfOrNull { it.tradeId } }
}

/** Rows waiting to enter, as Open Orders sorts orders, by each row's first order in that order. */
private fun orderRowComparator(sort: ListSort<OrderSortField>): Comparator<PairRow> {
    val byOrder = orderComparator(sort)
    return Comparator { a, b ->
        val x = a.openTrades.openOrders().sortedWith(byOrder).firstOrNull()
        val y = b.openTrades.openOrders().sortedWith(byOrder).firstOrNull()
        when {
            x == null && y == null -> 0
            x == null -> 1
            y == null -> -1
            else -> byOrder.compare(x, y)
        }
    }
}

/**
 * Up to two letters for a bot's badge: the first letters of its words ("Demo bot" → "DB"), the
 * capitals of one camel-case word ("TestBot" → "TB"), else its first two letters ("binance" → "BI").
 */
fun botInitials(name: String): String {
    val words = name.split(' ', '-', '_', '.').filter { it.isNotBlank() }
    val letters = when {
        words.size > 1 -> words.mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }.joinToString("")
        words.size == 1 -> {
            val word = words.single().filter { it.isLetterOrDigit() }
            val capitals = word.filterIndexed { i, c -> i == 0 || c.isUpperCase() || (c.isDigit() && !word[i - 1].isDigit()) }
            if (capitals.length > 1) capitals else word
        }
        else -> ""
    }
    return letters.take(2).uppercase().ifEmpty { "?" }
}

private fun String.normalizedPair(): String =
    trim().uppercase().filterNot { it == '/' || it == ':' || it.isWhitespace() }
