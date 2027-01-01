package com.codeskraps.freqdroid.feature.dashboard.tradeslog

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.dashboard.scope.inStatsPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.feature.dashboard.scope.closedTradesPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Every closed trade in scope, oldest first, and the window the chart shows: FreqUI's way, all of
 * the history in the range selector and the chart opening on the latest trades (as many as fit,
 * [setVisibleCount]), instead of pages of 100.
 */
class TradesLogViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    botLocalDataSource: BotLocalDataSource,
    engine: SyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(TradesLogState())
    val state: StateFlow<TradesLogState> = _state.asStateFlow()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)

    /** How many trades a fresh window shows; set from the chart's width. */
    private var visibleCount = TRADES_LOG_MAX_INITIAL

    /** The scope the window was last laid out for; another one starts it afresh. */
    private var shownScope: Long? = null
    private var shownOnce = false

    /** The Stats period: only the trades it keeps count; everything until it's set. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    /** The first window's size, from the chart's width ([initialTradeCount]). */
    fun setVisibleCount(count: Int) {
        if (count == visibleCount) return
        visibleCount = count
        // Not yet moved by the user: lay it out again for the real width.
        val s = _state.value
        if (s.entries.isNotEmpty() && s.windowEnd == s.entries.lastIndex) {
            _state.update {
                it.copy(windowStart = (it.entries.size - count).coerceAtLeast(0))
            }
        }
    }

    init {
        viewModelScope.launch {
            combine(
                tradeLocalDataSource.observeClosedTrades().inStatsPeriod(period), scope,
                engine.closedTradesPending(botLocalDataSource, scope)
            ) { trades, botId, pending ->
                val entries = trades
                    .filter { botId == null || it.botId == botId }
                    .mapNotNull { t -> t.closeDate?.let { t to it } }
                    .sortedBy { it.second }
                    .map { (trade, closeDate) ->
                        TradeLogEntry(
                            tradeId = trade.tradeId,
                            pair = trade.pair,
                            profitPct = trade.profitRatio * 100.0,
                            closeDate = closeDate.take(10)
                        )
                    }
                Triple(botId, entries, pending)
            }.collect { (botId, entries, pending) ->
                val fresh = !shownOnce || botId != shownScope
                shownOnce = true
                shownScope = botId
                _state.update { current ->
                    val (start, end) = tradesLogWindow(
                        oldStart = current.windowStart,
                        oldEnd = current.windowEnd,
                        oldSize = current.entries.size,
                        newSize = entries.size,
                        visible = visibleCount,
                        fresh = fresh
                    )
                    TradesLogState(
                        entries = entries, windowStart = start, windowEnd = end,
                        isLoading = entries.isEmpty() && pending
                    )
                }
            }
        }
    }

    fun setWindow(start: Int, end: Int) {
        val size = _state.value.entries.size
        if (size == 0) return
        _state.update {
            it.copy(
                windowStart = start.coerceIn(0, size - 1),
                windowEnd = end.coerceIn(0, size - 1)
            )
        }
    }
}
