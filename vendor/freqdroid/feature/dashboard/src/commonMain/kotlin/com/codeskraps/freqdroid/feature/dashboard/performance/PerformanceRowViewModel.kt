package com.codeskraps.freqdroid.feature.dashboard.performance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.inPeriod
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.feature.common.ui.CumulativePoint
import com.codeskraps.freqdroid.feature.common.ui.cumulativePointsOf
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PerformanceRowState(
    /** The row's stats; null without a closed trade for it in the cache. */
    val stats: RowStats? = null,
    /** Its closed trades, newest first. */
    val closed: List<Trade> = emptyList(),
    /** Its cumulative profit over time ([cumulativePointsOf]). */
    val points: List<CumulativePoint> = emptyList(),
    /** The last total plus its open trades' profit; null with none open (or for exit reasons, which open trades haven't). */
    val openProjection: Double? = null,
    val openCount: Int = 0,
    /** Every bot's name by id, for the trades' cards when the row spans bots. */
    val botNames: Map<Long, String> = emptyMap(),
    val isLoading: Boolean = true
)

/**
 * A Performance row's screen ([AppRoute.PerformanceRow]): its trades from the app's cache, in the
 * scope, period and currency the route was opened with.
 */
class PerformanceRowViewModel(
    botLocalDataSource: BotLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource
) : ViewModel() {

    private val _state = MutableStateFlow(PerformanceRowState())
    val state: StateFlow<PerformanceRowState> = _state.asStateFlow()

    private val route = MutableStateFlow<AppRoute.PerformanceRow?>(null)

    init {
        viewModelScope.launch {
            combine(
                route.filterNotNull(),
                tradeLocalDataSource.observeClosedTrades(),
                tradeLocalDataSource.observeOpenTrades(),
                botLocalDataSource.observeBots()
            ) { r, closed, open, bots ->
                rowState(r, closed, open, currentTimeMillis()).copy(botNames = bots.associate { it.id to it.name })
            }.collect { new -> _state.update { new } }
        }
    }

    fun load(route: AppRoute.PerformanceRow) {
        this.route.value = route
    }
}

/** The Stats period as [AppRoute.PerformanceRow] carries it: blank for all of it. */
internal fun StatsPeriod.routeArg(): String = if (this == StatsPeriod.All) "" else encode()

/** A pair's row screen, in the Stats scope and period: Market's and Adds / trims' pair rows open it. */
internal fun pairRowRoute(pair: String, botId: Long?, period: StatsPeriod) =
    AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, pair, botId, period.routeArg())

/**
 * The trades of [closed] and [open] that [route]'s row has: its bot (or all), its period at
 * [nowMs], its currency, and its label on its tab ([rowLabel]).
 */
internal fun rowState(route: AppRoute.PerformanceRow, closed: List<Trade>, open: List<Trade>, nowMs: Long): PerformanceRowState {
    val period = StatsPeriod.decode(route.period)
    fun List<Trade>.ofRow() = filter { t ->
        (route.botId == null || t.botId == route.botId) &&
            (route.currency.isEmpty() || quoteCurrency(t.pair) == route.currency) &&
            rowLabel(route.tab, t) == route.label
    }.inPeriod(period, nowMs)
    val rowClosed = closed.ofRow()
    // An open trade has no exit reason yet, so it's in no Exits or Mix Tag row.
    val rowOpen = if (route.tab == PerformanceTab.EXITS || route.tab == PerformanceTab.MIX_TAG) emptyList() else open.ofRow()
    val points = cumulativePointsOf(rowClosed)
    return PerformanceRowState(
        stats = rowStats(rowClosed, route.tab, route.label),
        closed = rowClosed.sortedByDescending { it.closeDate.orEmpty() },
        points = points,
        openProjection = if (rowOpen.isEmpty()) null else (points.lastOrNull()?.cumProfit ?: 0.0) + rowOpen.sumOf { it.profitAbs },
        openCount = rowOpen.size,
        isLoading = false
    )
}
