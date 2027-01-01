package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How far a value moved over a stretch, in percent of what it was as the stretch began. */
internal data class ChangeOver(
    /** From 0 where the stretch begins to [pct] where it ends. */
    val points: List<WalletChartPoint>,
    val pct: Double,
    /** The same in what the points are in. */
    val amount: Double
)

/**
 * These points (oldest first) over [fromMs] to [toMs]. What it was as that began is its latest
 * value by then, or its first when it has none so early. Null without a value to start from.
 */
internal fun List<WalletPoint>.changeOver(fromMs: Long, toMs: Long): ChangeOver? {
    val base = (lastOrNull { it.timestampMs <= fromMs } ?: firstOrNull())?.totalQuote?.takeIf { it > 0.0 } ?: return null
    val inside = filter { it.timestampMs in (fromMs + 1)..toMs }
    val last = inside.lastOrNull()?.totalQuote ?: base
    fun pct(value: Double) = (value / base - 1.0) * 100.0
    val points = buildList {
        add(WalletChartPoint(fromMs, 0.0))
        inside.mapTo(this) { WalletChartPoint(it.timestampMs, pct(it.totalQuote)) }
        // A balance that only has a point per closed trade stays where it was until the end.
        if (last().timestampMs < toMs) add(WalletChartPoint(toMs, pct(last)))
    }
    return ChangeOver(points, pct(last), last - base)
}

internal data class RunMarketState(
    /** What 1 put in the market at the run's start was worth, over the run; empty when the server has none. */
    val market: List<WalletPoint> = emptyList(),
    /** The backtest's wallet over the run. */
    val equity: List<WalletPoint> = emptyList(),
    val stakeCurrency: String = "",
    /** The part shown: indices into [market], both inclusive. */
    val windowStart: Int = 0,
    val windowEnd: Int = 0,
    /** The Stats period's part, whatever the selector was moved to since. */
    val periodStart: Int = 0,
    val periodEnd: Int = 0,
    val isLoading: Boolean = true,
    /** The market couldn't be asked for. */
    val failed: Boolean = false
) {
    val hasMarket: Boolean get() = market.size > 1

    /** On the Stats period: for the grid's card, which has no selector to show what it's on. */
    fun overPeriod(): RunMarketState = copy(windowStart = periodStart, windowEnd = periodEnd)

    /** To the run's end it takes in the last trades' close, a candle after the market's last. */
    private val span: LongRange?
        get() {
            if (!hasMarket) return null
            val end = market[windowEnd].timestampMs
            val last = if (windowEnd == market.lastIndex) equity.lastOrNull()?.timestampMs ?: end else end
            return market[windowStart].timestampMs..maxOf(end, last)
        }

    val marketChange: ChangeOver? by lazy { span?.let { market.changeOver(it.first, it.last) } }
    val profit: ChangeOver? by lazy { span?.let { equity.changeOver(it.first, it.last) } }
}

/**
 * Stats → Market of a backtest: the market candle by candle, as the server saved it with the run
 * ([market]), and the backtest's wallet over the same time.
 */
internal class RunMarketViewModel(
    private val market: suspend () -> List<WalletPoint>?,
    private val cache: BotStatsCacheLocalDataSource,
    /** The balance the run ended with: the wallet's last candle is from before the last trades' closing fees. */
    private val end: WalletPoint
) : ViewModel() {

    private val _state = MutableStateFlow(RunMarketState())
    val state: StateFlow<RunMarketState> = _state.asStateFlow()

    private var period: StatsPeriod = StatsPeriod.All
    private var job: Job? = null

    init {
        load()
        viewModelScope.launch {
            // The balance after each close first, then the wallet by the candle.
            cache.observeWalletHistory(BACKTEST_BOT_ID).collect { cached ->
                val history = cached?.value ?: return@collect
                _state.update { it.copy(equity = history.points.filter { p -> p.timestampMs < end.timestampMs } + end, stakeCurrency = history.stakeCurrency) }
            }
        }
    }

    fun load() {
        job?.cancel()
        _state.update { it.copy(isLoading = true, failed = false) }
        job = viewModelScope.launch {
            val points = try {
                market().orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Throwable: a long run's can be too big for a phone.
                _state.update { it.copy(isLoading = false, failed = true) }
                return@launch
            }
            _state.update { it.copy(market = points, isLoading = false).showing(period) }
        }
    }

    /** The Stats period: the charts open on it, and the selector still moves. */
    fun setPeriod(value: StatsPeriod) {
        if (value == period) return
        period = value
        _state.update { it.showing(value) }
    }

    fun setWindow(start: Int, end: Int) = _state.update { it.window(start, end) }

    private fun RunMarketState.showing(period: StatsPeriod): RunMarketState =
        over(period).let { it.copy(periodStart = it.windowStart, periodEnd = it.windowEnd) }

    private fun RunMarketState.over(period: StatsPeriod): RunMarketState {
        val window = period.window(currentTimeMillis()) ?: return window(0, market.lastIndex)
        val start = market.indexOfFirst { it.timestampMs >= window.fromMs }.takeIf { it >= 0 } ?: market.lastIndex
        val toMs = window.toMs
        return window(start, if (toMs == null) market.lastIndex else market.indexOfLast { it.timestampMs <= toMs })
    }

    /** Never less than two points: a stretch of time. */
    private fun RunMarketState.window(start: Int, end: Int): RunMarketState {
        if (!hasMarket) return this
        val from = start.coerceIn(0, market.lastIndex - 1)
        return copy(windowStart = from, windowEnd = end.coerceIn(from + 1, market.lastIndex))
    }
}
