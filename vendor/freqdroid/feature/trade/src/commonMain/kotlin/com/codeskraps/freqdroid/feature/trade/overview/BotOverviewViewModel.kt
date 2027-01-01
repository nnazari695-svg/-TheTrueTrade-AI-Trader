package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.util.runCatchingCancellable
import com.codeskraps.freqdroid.domain.datasource.BotEventNudges
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.model.BotEvent
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import com.codeskraps.freqdroid.feature.common.navigation.sameConnectionAs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.BotControlDataSource
import com.codeskraps.freqdroid.domain.datasource.PairlistActionDataSource
import com.codeskraps.freqdroid.feature.common.ui.BotControlActionHandler
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.key
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.sync.ClosedTradesGeneration
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import kotlinx.coroutines.flow.filter
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.botStatus
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.seconds
import com.codeskraps.freqdroid.domain.usecase.ResyncBotUseCase
import com.codeskraps.freqdroid.feature.common.sort.ClosedTradeFilter
import com.codeskraps.freqdroid.feature.common.sort.FillFilter
import com.codeskraps.freqdroid.feature.common.sort.ListSortStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Open trades and balance: the live profit in the header. */
private val FAST_SYNC_INTERVAL = 1.seconds
private val FAST_KINDS = listOf(SyncKind.OpenTrades, SyncKind.Balance)
private val SLOW_SYNC_INTERVAL = 30.seconds
// Locks too, though the engine refreshes them on a close and on StateChanged: the header's
// "Updated X ago" is the oldest of these.
private val SLOW_KINDS = listOf(SyncKind.General, SyncKind.WalletHistory, SyncKind.Pairlist, SyncKind.PairLocks)
private const val FILLS_FETCH_LIMIT = 1000
/**
 * Every closed trade of the bot: the period stats (win rate, PnL, ROE, Sharpe, Sortino,
 * drawdown) need the full history, and a capped page made "All" cover only the newest trades.
 * The screen still renders at most CLOSED_TRADES_DISPLAY_CAP of them.
 */
private const val CLOSED_TRADES_FETCH_ALL = Int.MAX_VALUE

class BotOverviewViewModel(
    private val remoteDataSource: BotStatsRemoteDataSource,
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val engine: SyncEngine,
    private val closedTrades: ClosedTradesGeneration,
    private val cache: BotStatsCacheLocalDataSource,
    botControlDataSource: BotControlDataSource,
    private val pairlistActionDataSource: PairlistActionDataSource,
    private val settings: SettingsLocalDataSource,
    private val resyncBot: ResyncBotUseCase,
    /** The lists' saved sort orders, shared with the Pairs tab. */
    val sorts: ListSortStore,
    botEvents: BotEventSource = NoBotEvents,
    private val now: () -> Long = ::systemTimeMs
) : ViewModel() {

    private val _state = MutableStateFlow(BotOverviewState())
    val state: StateFlow<BotOverviewState> = _state.asStateFlow()

    /** Start, stop, pause, reload config and force exit all in the top bar's menu. */
    val botControl = BotControlActionHandler(
        scope = viewModelScope,
        dataSource = botControlDataSource,
        onActionCompleted = { slowFetch() }
    )

    private var currentBot: Bot? = null

    // Fills' and Closed Trades' filters: for this visit to this bot, not saved (their sorts are).
    private val _fillFilter = MutableStateFlow(FillFilter())
    val fillFilter: StateFlow<FillFilter> = _fillFilter.asStateFlow()
    private val _closedFilter = MutableStateFlow(ClosedTradeFilter())
    val closedFilter: StateFlow<ClosedTradeFilter> = _closedFilter.asStateFlow()

    fun setFillFilter(filter: FillFilter) { _fillFilter.value = filter }
    fun setClosedFilter(filter: ClosedTradeFilter) { _closedFilter.value = filter }

    // The bot started, stopped, paused, locked pairs or changed its pairlist: refresh the health
    // and local lists now (the engine brings the cached kinds forward itself).
    private val slowNudges = BotEventNudges(botEvents, viewModelScope) { event ->
        event.botId == currentBot?.id && (event is BotEvent.StateChanged || event is BotEvent.PairlistChanged)
    }

    /** The bot the screen shows, null before the first [setBot]. */
    val shownBot: Bot? get() = currentBot
    /** The engine's focus on [currentBot] while the screen is resumed. */
    private val focuses = mutableListOf<FocusHandle>()
    private var autoSync = false
    private var fillsJob: Job? = null
    private var closedJob: Job? = null
    private var slowSyncJob: Job? = null
    private var openTradesJob: Job? = null
    private val cacheJobs = mutableListOf<Job>()

    /** Per-kind fetched-at, driving [BotOverviewState.lastUpdatedMs] = min(non-null values). */
    private val fetchedAt = mutableMapOf<String, Long>()

    fun setBot(bot: Bot) {
        // Same server and credentials: keep the fresh copy (name, order) without a reload.
        // A URL or credential edit on the same id falls through and restarts everything.
        if (bot.sameConnectionAs(currentBot)) { currentBot = bot; return }
        if (bot.id != currentBot?.id) {
            _fillFilter.value = FillFilter()
            _closedFilter.value = ClosedTradeFilter()
        }
        currentBot = bot
        openTradesJob?.cancel()
        openTradesJob = null
        cacheJobs.forEach { it.cancel() }
        cacheJobs.clear()
        fetchedAt.clear()
        _state.update {
            BotOverviewState(
                selectedPeriod = it.selectedPeriod,
                selectedTab = it.selectedTab,
                chart = it.chart
            )
        }
        ensureOpenTradesObserved(bot)
        observeCache(bot)
        if (autoSync) focus(bot)
        viewModelScope.launch { loadLocalLists(bot) }
        viewModelScope.launch { slowFetch() }
        viewModelScope.launch { fastFetch() }
    }

    private var chipsRestoredFor: Long? = null

    /**
     * Sets the period, chart and tab chips as the user left them on [botId], else their last
     * pick on any bot. Called before the screen's first frame, so it doesn't open on the
     * defaults and then jump (a tab change scrolls the list to the tabs).
     */
    fun restoreChips(botId: Long) {
        if (chipsRestoredFor == botId) return
        chipsRestoredFor = botId
        _state.update {
            it.copy(
                selectedPeriod = settings.getEnum(
                    ViewStateKeys.botPeriod(botId),
                    settings.getEnum(ViewStateKeys.BOT_PERIOD, it.selectedPeriod)
                ),
                selectedTab = settings.getEnum(
                    ViewStateKeys.botTab(botId),
                    settings.getEnum(ViewStateKeys.BOT_TAB, it.selectedTab)
                ),
                chart = settings.getEnum(
                    ViewStateKeys.botChart(botId),
                    settings.getEnum(ViewStateKeys.BOT_CHART, it.chart)
                )
            )
        }
    }

    /**
     * Menu → Full re-sync: forget this bot's trades, fills and cached stats and fetch them all
     * again (a bot restarted on a new database). The screen empties and fills back in.
     */
    fun resync() {
        val bot = currentBot ?: return
        if (_state.value.isResyncing) return
        viewModelScope.launch {
            _state.update {
                BotOverviewState(
                    selectedPeriod = it.selectedPeriod,
                    selectedTab = it.selectedTab,
                    chart = it.chart,
                    isResyncing = true
                )
            }
            fetchedAt.clear()
            try {
                runCatchingCancellable { resyncBot(bot.id) }
                coroutineScope {
                    launch { slowFetch() }
                    launch { fastFetch() }
                }
            } finally {
                _state.update { it.copy(isResyncing = false) }
            }
        }
    }

    fun startAutoSync() {
        autoSync = true
        currentBot?.let(::focus)
        if (slowSyncJob?.isActive != true) {
            slowSyncJob = viewModelScope.launch {
                while (true) {
                    currentBot?.let { slowLocal(it) }
                    slowNudges.await(SLOW_SYNC_INTERVAL.inWholeMilliseconds)
                }
            }
        }
    }

    fun stopAutoSync() {
        autoSync = false
        unfocus()
        slowSyncJob?.cancel()
        slowSyncJob = null
    }

    /** Asks the engine to keep [bot]'s kinds fresh, and reloads the fills after each /status. */
    private fun focus(bot: Bot) {
        unfocus()
        val only = setOf(bot.id)
        FAST_KINDS.forEach { focuses += engine.focus(it, only, FAST_SYNC_INTERVAL) }
        SLOW_KINDS.forEach { focuses += engine.focus(it, only, SLOW_SYNC_INTERVAL) }
        // A close (or the first sync of a new bot) saved closed trades: show them now.
        closedJob = viewModelScope.launch {
            closedTrades.changes.filter { it == bot.id }.collect { loadLocalLists(bot) }
        }
        // Open trades' fills arrive with /status, so the Fills tab follows it.
        fillsJob = viewModelScope.launch {
            engine.status.map { it[SyncKey(SyncKind.OpenTrades, bot.id)]?.lastSuccessMs }
                .distinctUntilChanged()
                .collect { if (it != null) loadFills(bot) }
        }
    }

    private fun unfocus() {
        focuses.forEach { it.release() }
        focuses.clear()
        fillsJob?.cancel()
        fillsJob = null
        closedJob?.cancel()
        closedJob = null
    }

    fun selectPeriod(period: OverviewPeriod) {
        if (_state.value.selectedPeriod == period) return
        _state.update { it.copy(selectedPeriod = period) }
        save(ViewStateKeys::botPeriod, ViewStateKeys.BOT_PERIOD, period)
    }

    fun selectTab(tab: OverviewTab) {
        if (_state.value.selectedTab == tab) return
        _state.update { it.copy(selectedTab = tab) }
        save(ViewStateKeys::botTab, ViewStateKeys.BOT_TAB, tab)
    }

    fun selectChart(chart: OverviewChart) {
        if (_state.value.chart == chart) return
        _state.update { it.copy(chart = chart) }
        save(ViewStateKeys::botChart, ViewStateKeys.BOT_CHART, chart)
    }

    /** Keeps a chip pick for this bot, and as the default for bots without their own. */
    private fun save(botKey: (Long) -> String, lastKey: String, value: Enum<*>) {
        val botId = chipsRestoredFor ?: currentBot?.id ?: return
        settings.putEnum(botKey(botId), value)
        settings.putEnum(lastKey, value)
    }

    /** Adds [pair] to the bot's blacklist. The cache observer shows the new list. */
    fun addBlacklistPair(pair: String) {
        val trimmed = pair.trim().uppercase()
        if (trimmed.isBlank()) return
        mutatePairlist("Couldn't add $trimmed to the blacklist") {
            applyBlacklist(it, pairlistActionDataSource.addToBlacklist(it.id, trimmed))
        }
    }

    fun removeBlacklistPair(pair: String) {
        mutatePairlist("Couldn't remove $pair from the blacklist") {
            applyBlacklist(it, pairlistActionDataSource.removeFromBlacklist(it.id, pair))
        }
    }

    fun deleteLock(lockId: Int) {
        mutatePairlist("Couldn't delete the lock") {
            cache.savePairLocks(it.id, remoteDataSource.deletePairLock(it, lockId), now())
        }
    }

    /** Locks [pair] for [durationMs] from now (`POST /locks`). The cache observer shows the lock. */
    fun addLock(pair: String, side: String, durationMs: Long, reason: String) {
        val trimmed = pair.trim().uppercase()
        if (trimmed.isBlank()) return
        mutatePairlist("Couldn't lock $trimmed") {
            val locks = remoteDataSource.addPairLock(it, trimmed, side, now() + durationMs, reason)
            cache.savePairLocks(it.id, locks, now())
        }
    }

    fun dismissPairError() {
        _state.update { it.copy(pairError = null) }
    }

    private fun mutatePairlist(failure: String, block: suspend (Bot) -> Unit) {
        val bot = currentBot ?: return
        if (_state.value.isMutatingPairs) return
        _state.update { it.copy(isMutatingPairs = true, pairError = null) }
        viewModelScope.launch {
            val error = try {
                block(bot)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "$failure: ${e.message}"
            }
            _state.update { it.copy(isMutatingPairs = false, pairError = error) }
        }
    }

    private suspend fun applyBlacklist(bot: Bot, blacklist: List<String>) {
        cache.savePairlist(bot.id, _state.value.pairlistInfo.copy(blacklist = blacklist), now())
    }

    private suspend fun loadLocalLists(bot: Bot) {
        val closed = runCatchingCancellable {
            tradeLocalDataSource.getClosedTradesPaged(bot.id, CLOSED_TRADES_FETCH_ALL, 0)
        }.getOrNull().orEmpty()
        _state.update { it.copy(closedTrades = closed, isLoading = false) }
        loadFills(bot)
    }

    private suspend fun loadFills(bot: Bot) {
        val fills = runCatchingCancellable {
            tradeLocalDataSource.getRecentFillsForBot(bot.id, FILLS_FETCH_LIMIT)
        }.getOrNull() ?: return
        val older = runCatchingCancellable {
            tradesCutBy(fills).flatMap { tradeLocalDataSource.getFillsForTrade(bot.id, it) }
        }.getOrNull().orEmpty()
        _state.update { it.copy(fills = (fills + older).distinctBy { fill -> fill.key }) }
    }

    /**
     * The trades that [FILLS_FETCH_LIMIT] may have left without their first fills: those opened
     * before the oldest one fetched. Without them an add would pass for the entry, and an exit's
     * average price would be wrong.
     */
    private fun tradesCutBy(fills: List<Fill>): Set<Int> {
        if (fills.size < FILLS_FETCH_LIMIT) return emptySet()
        val oldest = fills.mapNotNull { it.orderTimestamp }.minOrNull() ?: return emptySet()
        val ids = fills.mapTo(mutableSetOf()) { it.tradeId }
        val state = _state.value
        return (state.openTrades + state.closedTrades)
            .filter { it.tradeId in ids && (parseDateToEpochMs(it.openDate) ?: 0L) <= oldest }
            .mapTo(mutableSetOf()) { it.tradeId }
    }

    /** Open trades and balance now, on opening the bot or after a resync. */
    private suspend fun fastFetch() {
        val bot = currentBot ?: return
        engine.refreshAll(FAST_KINDS, bot.id)
        loadFills(bot)
    }

    /**
     * The heavier kinds now (general info, wallet history, pairlist, pair locks), and what isn't
     * cached: health and the local lists. Observers in [observeCache] push the
     * cached values into the UI state.
     */
    private suspend fun slowFetch() {
        val bot = currentBot ?: return
        coroutineScope {
            launch { engine.refreshAll(SLOW_KINDS, bot.id) }
            launch { slowLocal(bot) }
        }
    }

    private suspend fun slowLocal(bot: Bot) = coroutineScope {
        launch {
            // Slow-loop cadence is plenty: the warning is about minutes of silence.
            // A failed fetch keeps the last value rather than flapping the banner.
            val health = try {
                remoteDataSource.fetchHealth(bot)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (health != null && currentBot?.id == bot.id) {
                _state.update { it.copy(health = health, healthCheckedAtMs = now()) }
            }
        }
        launch { loadLocalLists(bot) }
    }

    private fun observeCache(bot: Bot) {
        cacheJobs += viewModelScope.launch {
            engine.status.map { it.botStatus(bot.id) }.distinctUntilChanged().collect { status ->
                _state.update { it.copy(connection = status) }
            }
        }
        cacheJobs += viewModelScope.launch {
            cache.observeGeneralInfo(bot.id).collect { cached ->
                val info = cached?.value?.toDomain(bot)
                updateFetchedAt(KIND_GENERAL_INFO, cached?.fetchedAtMs)
                _state.update { it.copy(generalInfo = info, isLoading = false, error = null) }
            }
        }
        cacheJobs += viewModelScope.launch {
            cache.observeBalance(bot.id).collect { cached ->
                updateFetchedAt(KIND_BALANCE, cached?.fetchedAtMs)
                _state.update {
                    it.copy(
                        balance = cached?.value ?: it.balance,
                        balanceLoaded = it.balanceLoaded || cached != null,
                        balanceFetchedAtMs = cached?.fetchedAtMs ?: it.balanceFetchedAtMs,
                        isLoading = false,
                        error = null
                    )
                }
            }
        }
        cacheJobs += viewModelScope.launch {
            cache.observeWalletHistory(bot.id).collect { cached ->
                updateFetchedAt(KIND_WALLET_HISTORY, cached?.fetchedAtMs)
                _state.update { it.copy(walletHistory = cached?.value, isLoading = false, error = null) }
            }
        }
        cacheJobs += viewModelScope.launch {
            cache.observePairlist(bot.id).collect { cached ->
                updateFetchedAt(KIND_PAIRLIST, cached?.fetchedAtMs)
                _state.update {
                    it.copy(
                        pairlistInfo = cached?.value ?: it.pairlistInfo,
                        isLoading = false,
                        error = null
                    )
                }
            }
        }
        cacheJobs += viewModelScope.launch {
            cache.observePairLocks(bot.id).collect { cached ->
                updateFetchedAt(KIND_PAIR_LOCKS, cached?.fetchedAtMs)
                _state.update {
                    it.copy(
                        pairLocks = cached?.value ?: it.pairLocks,
                        isLoading = false,
                        error = null
                    )
                }
            }
        }
    }

    private fun updateFetchedAt(kind: String, fetchedAtMs: Long?) {
        if (fetchedAtMs == null) {
            fetchedAt.remove(kind)
        } else {
            fetchedAt[kind] = fetchedAtMs
        }
        val min = fetchedAt.values.minOrNull()
        _state.update { it.copy(lastUpdatedMs = min) }
    }

    private fun ensureOpenTradesObserved(bot: Bot) {
        if (openTradesJob?.isActive == true) return
        openTradesJob = viewModelScope.launch {
            tradeLocalDataSource.observeOpenTrades().collect { all ->
                _state.update {
                    it.copy(openTrades = all.filter { t -> t.botId == bot.id })
                }
            }
        }
    }

    private companion object {
        const val KIND_GENERAL_INFO = "general_info"
        const val KIND_BALANCE = "balance"
        const val KIND_WALLET_HISTORY = "wallet_history"
        const val KIND_PAIRLIST = "pairlist"
        const val KIND_PAIR_LOCKS = "pair_locks"
    }
}

private fun systemTimeMs(): Long = com.codeskraps.freqdroid.feature.common.util.currentTimeMillis()
