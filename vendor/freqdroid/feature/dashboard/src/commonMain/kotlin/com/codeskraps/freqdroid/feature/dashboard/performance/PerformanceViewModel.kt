package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.RowFigures
import com.codeskraps.freqdroid.domain.model.performanceRows
import com.codeskraps.freqdroid.domain.model.rowFigures
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.dashboard.general.within
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStats
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Performance only changes when a trade closes, and the engine refreshes it then; this is the
// most it waits without one (the engine's floor).
private const val SYNC_INTERVAL_MS = 15 * 60_000L

data class PerformanceScreenState(
    val stats: PerformanceStats = PerformanceStats(),
    val activeTab: PerformanceTab = PerformanceTab.PERFORMANCE,
    val isLoading: Boolean = true,
    val error: String? = null,
    /** The cached closed trades in scope. */
    val closedTrades: List<Trade> = emptyList(),
    /** The Stats scope and period, for a row's screen ([AppRoute.PerformanceRow]). */
    val botId: Long? = null,
    val period: StatsPeriod = StatsPeriod.All,
    /** What the bots in scope make their profit in, the one with the most trades first. */
    val currencies: List<String> = emptyList(),
    /** The one [stats] is in: amounts in different currencies can't be added up. */
    val currency: String = "",
    /** Whether there are more figures to show ([figures]): only for a backtest. */
    val hasFigures: Boolean = false,
    val showFigures: Boolean = false,
    /** What each row of [figuresTab] is worth, by its label; empty until they're worked out. */
    val figures: Map<String, RowFigures> = emptyMap(),
    val figuresTab: PerformanceTab? = null,
) {
    /** [closedTrades] in [currency]: a tag's trades can be in several. */
    val shownTrades: List<Trade>
        get() = if (currencies.size < 2) closedTrades else closedTrades.filter { quoteCurrency(it.pair) == currency }
}

/** An opened backtest as the rows' ratios need it: all its trades, the balance it began with and its days. */
class RunTrades(val trades: List<Trade>, val startingBalance: Double, val span: LongRange)

/** @param run the backtest it's of; null for the bots, whose rows have no ratios. */
class PerformanceViewModel(
    botLocalDataSource: BotLocalDataSource,
    cache: BotStatsCacheLocalDataSource,
    private val settings: SettingsLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource,
    engine: SyncEngine,
    private val run: RunTrades? = null,
    worker: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val _state = MutableStateFlow(
        PerformanceScreenState(
            activeTab = settings.getEnum(ViewStateKeys.STATS_PERFORMANCE_TAB, PerformanceTab.PERFORMANCE),
            hasFigures = run != null,
            showFigures = run != null && settings.getString(ViewStateKeys.STATS_PERFORMANCE_FIGURES, "") == "true"
        )
    )
    val state: StateFlow<PerformanceScreenState> = _state.asStateFlow()

    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.Performance, SYNC_INTERVAL_MS,
        observe = cache::observePerformance
    )

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)
    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    private val pickedCurrency = MutableStateFlow<String?>(null)

    /** The cached closed trades in scope and period. */
    private val scoped = combine(tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope) { trades, botId ->
        if (botId == null) trades else trades.filter { it.botId == botId }
    }

    init {
        viewModelScope.launch {
            combine(
                sync.state, pickedCurrency, period, scoped, tradeLocalDataSource.observeFills(open = false)
            ) { stats, picked, period, trades, fills ->
                if (period == StatsPeriod.All) serverRows(stats, picked) else periodRows(trades, fills, picked, stats)
            }.collect { new -> _state.update { new(it) } }
        }
        viewModelScope.launch {
            scoped.collect { trades -> _state.update { it.copy(closedTrades = trades) } }
        }
    }

    init {
        if (run != null) viewModelScope.launch {
            combine(_state.map { it.activeTab to it.showFigures }.distinctUntilChanged(), period) { (tab, shown), period ->
                tab to if (!shown) emptyMap() else {
                    val window = period.window(currentTimeMillis())
                    val span = if (window == null) run.span else run.span.within(window)
                    if (span == null) emptyMap() else rowFigures(run.trades, run.startingBalance, span, window) { rowLabel(tab, it) }
                }
            }.flowOn(worker).collect { (tab, figures) -> _state.update { it.copy(figures = figures, figuresTab = tab) } }
        }
    }

    /**
     * A period's rows from the cached trades, as FreqTrade's endpoints would give them for a start
     * date ([performanceRows]), in one currency at a time.
     */
    private fun periodRows(
        trades: List<Trade>,
        fills: List<Fill>,
        picked: String?,
        stats: CachedStats<PerformanceStats>
    ): (PerformanceScreenState) -> PerformanceScreenState {
        val byCurrency = trades.groupBy { quoteCurrency(it.pair) }
        val currencies = byCurrency.entries.sortedByDescending { it.value.size }.map { it.key }
        val currency = picked?.takeIf { it in byCurrency } ?: currencies.firstOrNull().orEmpty()
        val shown = byCurrency[currency].orEmpty()
        fun rows(tab: PerformanceTab) = performanceRows(shown, fills) { rowLabel(tab, it) }
        val merged = PerformanceStats(
            performance = rows(PerformanceTab.PERFORMANCE),
            entries = rows(PerformanceTab.ENTRIES),
            exits = rows(PerformanceTab.EXITS),
            mixTags = rows(PerformanceTab.MIX_TAG)
        )
        return { it.copy(stats = merged, currencies = currencies, currency = currency, isLoading = trades.isEmpty() && stats.isLoading, error = null) }
    }

    /** All of it: the bots' own rows, merged per currency. */
    private fun serverRows(stats: CachedStats<PerformanceStats>, picked: String?): (PerformanceScreenState) -> PerformanceScreenState {
        run {
            run {
                val byCurrency = stats.perBot.map { (_, perf) -> perf }.groupBy { it.currency }
                val currencies = byCurrency.filterKeys { it.isNotEmpty() }.entries
                    .sortedByDescending { (_, perfs) -> perfs.sumOf { p -> p.performance.sumOf { it.count } } }
                    .map { it.key }
                val currency = picked?.takeIf { it in currencies } ?: currencies.firstOrNull().orEmpty()
                val allStats = byCurrency[currency].orEmpty() +
                    (if (currency.isEmpty()) emptyList() else byCurrency[""].orEmpty())
                val merged = PerformanceStats(
                    performance = mergeStatsRows(allStats.flatMap { it.performance }),
                    entries = mergeStatsRows(allStats.flatMap { it.entries }),
                    exits = mergeStatsRows(allStats.flatMap { it.exits }),
                    mixTags = mergeStatsRows(allStats.flatMap { it.mixTags })
                )
                return { it.copy(stats = merged, currencies = currencies, currency = currency, isLoading = stats.isLoading, error = stats.error) }
            }
        }
    }

    fun setPeriod(value: StatsPeriod) {
        period.value = value
        _state.update { it.copy(period = value) }
    }

    fun setScope(botId: Long?) {
        scope.value = botId
        _state.update { it.copy(botId = botId) }
        sync.setScope(botId)
    }

    fun setCurrency(currency: String) {
        pickedCurrency.value = currency
    }

    fun setTab(tab: PerformanceTab) {
        settings.putEnum(ViewStateKeys.STATS_PERFORMANCE_TAB, tab)
        _state.update { it.copy(activeTab = tab) }
    }

    fun setShowFigures(show: Boolean) {
        settings.putString(ViewStateKeys.STATS_PERFORMANCE_FIGURES, show.toString())
        _state.update { it.copy(showFigures = show) }
    }

    fun startAutoSync() = sync.start()

    fun stopAutoSync() = sync.stop()

    /** A bot trades in one stake currency, its pairs' quote; "" without a closed trade. */
    private val PerformanceStats.currency: String get() = performance.firstOrNull()?.let { quoteCurrency(it.label) }.orEmpty()

    private fun mergeStatsRows(rows: List<StatsRow>): List<StatsRow> {
        return rows.groupBy { it.label }.map { (label, group) ->
            val totalCount = group.sumOf { it.count }
            val totalProfitAbs = group.sumOf { it.profitAbs }
            val avgProfitPct = if (totalCount > 0)
                group.sumOf { it.profitPct * it.count } / totalCount
            else
                0.0
            StatsRow(label = label, profitPct = avgProfitPct, profitAbs = totalProfitAbs, count = totalCount)
        }.sortedByDescending { it.profitAbs }
    }
}
