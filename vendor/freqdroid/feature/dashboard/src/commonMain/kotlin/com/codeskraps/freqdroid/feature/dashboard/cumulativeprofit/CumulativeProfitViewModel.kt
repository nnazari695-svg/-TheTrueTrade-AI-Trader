package com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.EdgeMetric
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.rollingEdge
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.ui.cumulativePointsOf
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import com.codeskraps.freqdroid.feature.dashboard.scope.SavedChartWindow
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private class Scoped(val botId: Long?, val closed: List<Trade>, val open: List<Trade>, val pending: Boolean, val allClosed: List<Trade>)

class CumulativeProfitViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val settings: SettingsLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(
        CumulativeProfitState(edgeMetric = settings.getEnum(ViewStateKeys.STATS_EDGE_METRIC, EdgeMetric.WIN_RATE))
    )
    val state: StateFlow<CumulativeProfitState> = _state.asStateFlow()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    private val window = SavedChartWindow(settings, viewModelScope, ViewStateKeys::statsCumulativeWindow)

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period),
                tradeLocalDataSource.observeOpenTrades().inStatsPeriod(period),
                scope,
                engine.closedTradesPending(botLocalDataSource, scope),
                tradeLocalDataSource.observeClosedTrades()
            ) { closed, open, botId, pending, allClosed ->
                Scoped(
                    botId,
                    if (botId == null) closed else closed.filter { it.botId == botId },
                    if (botId == null) open else open.filter { it.botId == botId },
                    pending,
                    if (botId == null) allClosed else allClosed.filter { it.botId == botId }
                )
            }
                .collect { scoped ->
                    val botId = scoped.botId
                    val open = scoped.open
                    // Closed trades by close, those whose close date reads: the points' and the Edge panel's
                    // trades, one each, the same.
                    val sorted = scoped.closed
                        .mapNotNull { t -> t.closeDate?.let { parseDateToEpochMs(it) }?.let { t to it } }
                        .sortedBy { it.second }

                    // A 0 when the first trade opened, then one per trade, with when it opened.
                    val points = cumulativePointsOf(sorted.map { it.first })
                    val cumSum = points.lastOrNull()?.cumProfit ?: 0.0

                    // Open projection: last cum value + sum of open unrealised P&L
                    val openProjection = if (open.isNotEmpty()) {
                        cumSum + open.sumOf { it.profitAbs }
                    } else null

                    val (newStart, newEnd) = window.indicesFor(botId, points.map { it.timestampMs })
                    val edge = edgeOf(scoped.allClosed, sorted.map { it.first })
                    _state.update {
                        CumulativeProfitState(
                            edge = edge.values,
                            edgeMetric = it.edgeMetric,
                            edgeInPercent = edge.inPercent,
                            edgeCurrency = edge.currency,
                            closedInScope = scoped.allClosed.size,
                            points = points,
                            openProjection = openProjection,
                            windowStart = newStart,
                            windowEnd = newEnd,
                            isLoading = points.isEmpty() && scoped.pending
                        )
                    }
                }
        }
    }

    fun setEdgeMetric(metric: EdgeMetric) {
        settings.putEnum(ViewStateKeys.STATS_EDGE_METRIC, metric)
        _state.update { it.copy(edgeMetric = metric) }
    }

    fun setWindow(start: Int, end: Int) {
        val size = _state.value.points.size
        if (size == 0) return
        _state.update {
            it.copy(
                windowStart = start.coerceIn(0, size - 1),
                windowEnd = end.coerceIn(0, size - 1)
            )
        }
        val current = _state.value
        window.update(current.points.map { it.timestampMs }, current.windowStart, current.windowEnd)
    }

    override fun onCleared() {
        window.flush()
    }
}

internal class Edge(val values: Map<EdgeMetric, List<Double?>>, val inPercent: Boolean, val currency: String)

/**
 * The Edge panel's lines for [shown] (the chart's trades, in close order, a null first for its
 * starting 0): each metric over the [allClosed] trades up to each one, those before the Stats
 * period included. Per trade is in % of stake when the trades are in more than one currency.
 */
internal fun edgeOf(allClosed: List<Trade>, shown: List<Trade>): Edge {
    val history = allClosed.filter { it.closeDate != null }.sortedBy { it.closeDate }
    val currencies = history.map { quoteCurrency(it.pair) }.distinct()
    val inPercent = currencies.size > 1
    val at = history.withIndex().associate { (i, t) -> (t.botId to t.tradeId) to i }
    val values = EdgeMetric.entries.associateWith { metric ->
        val line = rollingEdge(history, metric, inPercent)
        listOf(null) + shown.map { t -> at[t.botId to t.tradeId]?.let { line[it] } }
    }
    return Edge(if (shown.isEmpty()) emptyMap() else values, inPercent, if (inPercent) "" else currencies.singleOrNull().orEmpty())
}
