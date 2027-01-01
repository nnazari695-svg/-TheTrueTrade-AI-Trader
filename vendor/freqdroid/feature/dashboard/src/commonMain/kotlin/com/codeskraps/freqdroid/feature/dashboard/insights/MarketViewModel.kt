package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.dashboard.general.InvestedReturn
import com.codeskraps.freqdroid.feature.dashboard.general.investedReturns
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes

/** Each pair's price is a request of its own, and the moves are over weeks: no need to ask often. */
private val PRICES_INTERVAL = 5.minutes

internal data class MarketState(
    /** Null with no trades in view. */
    val market: Market? = null,
    /** The bots' return on their starting capital; null while one's isn't known. */
    val bot: InvestedReturn? = null,
    /** What the scope's trades made their profit in, the one with the most trades first. */
    val currencies: List<String> = emptyList(),
    val currency: String = "",
    val isLoading: Boolean = true,
    /** The current prices haven't been asked for yet, so pairs are at their last trade's. */
    val pricesPending: Boolean = true,
)

/** Stats → Market: the Stats scope's pairs against what the bots made, one currency at a time. */
internal class MarketViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val remote: BotStatsRemoteDataSource,
    private val engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(MarketState())
    val state: StateFlow<MarketState> = _state.asStateFlow()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)
    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)
    private val picked = MutableStateFlow<String?>(null)
    private val prices = MutableStateFlow<Map<BotPair, Double>>(emptyMap())
    /** The bots whose prices have been asked for, whether they came or not. */
    private val asked = MutableStateFlow<Set<Long>>(emptySet())

    private val generalSync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.General, PRICES_INTERVAL.inWholeMilliseconds, observe = cache::observeGeneralInfo
    )
    private val balanceSync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.Balance, PRICES_INTERVAL.inWholeMilliseconds, observe = cache::observeBalance
    )
    private var openTrades: FocusHandle? = null
    private var pricesJob: Job? = null

    private val trades = combine(
        tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), tradeLocalDataSource.observeOpenTrades().inStatsPeriod(period), scope
    ) { closed, open, botId -> (closed + open.filter { !it.isPendingEntry }).filter { botId == null || it.botId == botId } }

    private val returns: Flow<List<InvestedReturn>> = combine(generalSync.state, balanceSync.state) { infos, balances ->
        // A bot that hasn't answered would leave its profit out.
        if (infos.perBot.size < infos.bots.size) emptyList()
        else investedReturns(infos.perBot.map { (bot, info) -> info.toDomain(bot) }, balances.perBot.associate { it.first.id to it.second })
    }

    private val priced = combine(prices, asked) { prices, asked -> prices to asked }

    init {
        viewModelScope.launch {
            combine(
                combine(trades, picked) { trades, picked -> trades to picked },
                returns, priced, engine.closedTradesPending(botLocalDataSource, scope)
            ) { (trades, picked), returns, (prices, asked), pending ->
                val byCurrency = trades.groupBy { quoteCurrency(it.pair) }
                val currencies = byCurrency.entries.sortedByDescending { it.value.size }.map { it.key }
                val shown = picked?.takeIf { it in byCurrency } ?: currencies.firstOrNull().orEmpty()
                val inView = byCurrency[shown].orEmpty()
                MarketState(
                    market = market(inView, prices),
                    bot = returns.firstOrNull { it.currency == shown },
                    currencies = currencies,
                    currency = shown,
                    isLoading = byCurrency.isEmpty() && pending,
                    pricesPending = inView.any { it.botId !in asked }
                )
            }.distinctUntilChanged().collect { _state.value = it }
        }
    }

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
        generalSync.setScope(botId)
        balanceSync.setScope(botId)
    }

    fun setCurrency(currency: String) {
        picked.value = currency
    }

    fun startAutoSync() {
        generalSync.start()
        balanceSync.start()
        if (openTrades == null) openTrades = engine.focus(SyncKind.OpenTrades, null, 1.minutes)
        if (pricesJob?.isActive == true) return
        pricesJob = viewModelScope.launch {
            // Again when the bots in view, or the pairs they traded, change.
            combine(botLocalDataSource.observeBots(), trades) { bots, trades ->
                val pairs = trades.groupBy({ it.botId }, { it.pair }).mapValues { it.value.toSet() }
                bots.filter { it.isEnabled && it.id in pairs }.associateWith { pairs.getValue(it.id) }
            }.distinctUntilChanged().collectLatest { wanted ->
                while (true) {
                    coroutineScope { wanted.map { (bot, pairs) -> async { refreshPrices(bot, pairs) } }.awaitAll() }
                    delay(PRICES_INTERVAL)
                }
            }
        }
    }

    fun stopAutoSync() {
        generalSync.stop()
        balanceSync.stop()
        openTrades?.release()
        openTrades = null
        pricesJob?.cancel()
        pricesJob = null
    }

    /** Only of whitelisted pairs: FreqTrade stops updating the others' candles. */
    private suspend fun refreshPrices(bot: Bot, pairs: Set<String>) {
        try {
            engine.refresh(SyncKind.Pairlist, bot.id, maxAge = PRICES_INTERVAL)
            val whitelist = cache.observePairlist(bot.id).first()?.value?.whitelist.orEmpty().toSet()
            val found = remote.fetchLastPrices(bot, (pairs intersect whitelist).toList()).mapKeys { BotPair(bot.id, it.key) }
            // One that left the whitelist has no current price any more.
            prices.update { all -> all.filterKeys { it.botId != bot.id || it.pair in whitelist } + found }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The last prices stay; the next round asks again.
        }
        asked.update { it + bot.id }
    }
}
