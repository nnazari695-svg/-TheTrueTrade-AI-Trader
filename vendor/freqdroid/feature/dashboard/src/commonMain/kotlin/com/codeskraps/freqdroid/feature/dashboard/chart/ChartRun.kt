package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.chartCandles
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.ChartStrategy
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import com.codeskraps.freqdroid.domain.model.tradeTimeMs

/** ChartLib's zoom until the user pinches. */
private const val DEFAULT_VISIBLE = 100f

/** How many candles a place in the run opens with; panning slides on from there (RunWindow.kt). */
private const val WINDOW_CANDLES = 500

/** The most it holds for a trade that lasted longer than that. */
internal const val MAX_WINDOW_CANDLES = 2_000

/** How far outside its candle an entry may be: rounding, not another market. */
private const val PRICE_SLACK = 0.002

/** Candles left before a trade opens and after it closes. */
internal const val AROUND_TRADE = 20

/**
 * A finished backtest as [ChartViewModel] draws it: nothing refreshes, and it shows a stretch of
 * the run at a time ([RunPosition]), which follows the user's pan. Epoch ms, [toMs] the last candle's.
 */
class ChartRun(
    val fromMs: Long,
    val toMs: Long,
    internal val timeframe: String,
    /** The server's candles besides the strategy's; null when it has nothing to show them with. */
    private val stored: StoredRunCandles? = null,
    /** They come without a strategy, so nothing needs a warm-up. */
    internal val isPlain: Boolean = false,
    val candles: suspend (pair: String, range: LongRange, columns: List<String>) -> BacktestCandles
) {
    /** What the server has besides [pair]'s own; [columns] are the strategy's. */
    internal suspend fun others(pair: String, columns: List<String>): List<ChartCandles> =
        chartCandles(stored?.list().orEmpty().map { it.pair to it.timeframe }, pair, timeframe, columns)

    /** The same run on [of], one of [others]. */
    internal fun on(of: ChartCandles) = ChartRun(fromMs, toMs, of.timeframe, isPlain = true) { _, range, _ ->
        BacktestCandles(requireNotNull(stored).candles(StoredCandles(of.pair, of.timeframe), range))
    }

    // A result from before FreqTrade wrote its timeframe: any width will do to ask with.
    internal val candleMs: Long = (timeframeMinutes(timeframe) ?: 60) * 60_000L
}

/** The candles on a backtest's server, any pair and timeframe. */
interface StoredRunCandles {
    suspend fun list(): List<StoredCandles>
    suspend fun candles(of: StoredCandles, range: LongRange): CandleResult
}

/** Where in a backtest the chart is: the stretch it holds, and the trade it was brought to. */
data class RunPosition internal constructor(
    internal val run: ChartRun,
    /** The pair's trades, the first one first. */
    val trades: List<Trade>,
    /** The candles held. The chart opens on the last of them. */
    val window: LongRange,
    /** The trade shown, by its place in [trades]; null after moving through the candles. */
    val current: Int? = null,
    /** Candles across the chart for all of a long trade to fit; null for the usual zoom. */
    val fit: Float? = null,
    /** Whose indicators the candles have. */
    val strategy: ChartStrategy = ChartStrategy.Saved,
    /** Counts the places the chart was brought to: another one is another chart, a pan isn't. */
    val place: Int = 0
) {
    /** The trade before the one shown, or before the end of what's in [view] (null: not known yet). */
    fun previousTrade(view: LongRange?): Int? =
        (current?.minus(1) ?: trades.indexOfLast { it.closedMs <= (view ?: window).last }).takeIf { it in trades.indices }

    fun nextTrade(view: LongRange?): Int? =
        (current?.plus(1) ?: trades.indexOfFirst { it.closedMs > (view ?: window).last }).takeIf { it in trades.indices }

    /** The trade it was brought to is no longer the one shown once it's out of [view]. */
    internal fun seen(view: LongRange): RunPosition {
        val trade = current?.let { trades.getOrNull(it) } ?: return this
        return if (trade.openedMs <= view.last && trade.closedMs >= view.first) this else copy(current = null)
    }

    /** The trades with a mark in [window]. */
    internal val tradesShown: Set<Int>
        get() = trades.filter { it.openedMs <= window.last + run.candleMs && it.closedMs >= window.first }.mapTo(mutableSetOf()) { it.tradeId }

    internal fun atTrade(index: Int, visible: Float?): RunPosition {
        val trade = trades.getOrNull(index) ?: return this
        val end = minOf(run.toMs, trade.closedMs + AROUND_TRADE * run.candleMs)
        val start = minOf(end - (WINDOW_CANDLES - 1) * run.candleMs, trade.openedMs - AROUND_TRADE * run.candleMs)
        val across = (end - trade.openedMs) / run.candleMs + AROUND_TRADE
        val from = maxOf(start, end - (MAX_WINDOW_CANDLES - 1) * run.candleMs, run.fromMs)
        return copy(
            window = from..end,
            current = index,
            place = place + 1,
            // No more than there are: a wider zoom would leave the chart part empty.
            fit = minOf(across, (end - from) / run.candleMs + 1).toFloat().takeIf { it > (visible ?: DEFAULT_VISIBLE) }
        )
    }

    /** A chart's width of candles earlier or later, less a few so the eye keeps its place. Null at the run's end. */
    internal fun paged(later: Boolean, visible: Float?, view: LongRange? = null): RunPosition? {
        val across = ((fit ?: visible ?: DEFAULT_VISIBLE).toLong().coerceIn(10, WINDOW_CANDLES.toLong())) * run.candleMs
        val step = across * 4 / 5
        // The first page is a full one.
        val firstEnd = minOf(run.toMs, run.fromMs + across)
        // A chart opens with its end 30% from the right edge, and that part fills up with what comes after.
        val shownEnd = view?.let { it.first + across * 7 / 10 } ?: window.last
        if (view != null && (if (later) view.last >= run.toMs else view.first <= run.fromMs)) return null
        val end = if (later) minOf(shownEnd + step, run.toMs) else maxOf(shownEnd - step, firstEnd)
        if (view == null && (if (later) end <= window.last else end >= window.last)) return null
        return copy(window = maxOf(run.fromMs, end - (WINDOW_CANDLES - 1) * run.candleMs)..end, current = null, fit = null, place = place + 1)
    }

    /** With [ms] in what it holds, and more after it; null when it is already. */
    internal fun around(ms: Long): RunPosition? {
        val at = ms.coerceIn(run.fromMs, run.toMs)
        if (at in window) return null
        val end = minOf(run.toMs, at + WINDOW_CANDLES / 4 * run.candleMs)
        return copy(window = maxOf(run.fromMs, end - (WINDOW_CANDLES - 1) * run.candleMs)..end, current = null, fit = null, place = place + 1)
    }

    /** The same place on [other]'s candles, with the end of [view] where it was. */
    internal fun on(other: ChartRun, view: LongRange?): RunPosition {
        // On the chart it opens with, what's in view hasn't been said yet: its end is the window's.
        // Else the end of the last candle in view, not its opening: a 4h one holds hours of 5m ones.
        val end = minOf(run.toMs, view?.let { it.last + run.candleMs - 1 } ?: window.last)
        return copy(run = other, window = maxOf(run.fromMs, end - (WINDOW_CANDLES - 1) * other.candleMs)..end, fit = null, place = place + 1)
    }

    companion object {
        /** On [tradeId], or the pair's last trade, or the run's end when it has none. */
        internal fun of(run: ChartRun, trades: List<Trade>, tradeId: Int?, visible: Float?): RunPosition {
            val inOrder = trades.sortedWith(compareBy({ it.openedMs }, { it.tradeId }))
            val end = RunPosition(run, inOrder, maxOf(run.fromMs, run.toMs - (WINDOW_CANDLES - 1) * run.candleMs)..run.toMs)
            val index = inOrder.indexOfFirst { it.tradeId == tradeId }.takeIf { it >= 0 } ?: inOrder.lastIndex
            return end.atTrade(index, visible)
        }
    }
}

/**
 * Whether [candles] aren't those [trades] were made on: most of their entries are outside the candle
 * they filled in, which a backtest never does. The server's data was replaced since, or is another
 * exchange's, and the marks would be off the chart.
 */
internal fun pricesDiffer(candles: List<Candle>, trades: List<ChartTrade>, candleMs: Long): Boolean {
    val entries = trades.mapNotNull { trade ->
        val entry = trade.orders.filter { it.isEntry }.minByOrNull { it.timestampMs }
        val at = entry?.timestampMs ?: trade.openTimestampMs
        val price = entry?.price ?: trade.openRate
        val index = candles.binarySearchBy(at) { it.timestamp }.let { if (it >= 0) it else -it - 2 }
        // Not in the stretch, or in a hole of the data.
        val candle = candles.getOrNull(index)?.takeIf { at < it.timestamp + candleMs } ?: return@mapNotNull null
        price < candle.low * (1 - PRICE_SLACK) || price > candle.high * (1 + PRICE_SLACK)
    }
    return entries.count { it } * 2 > entries.size
}

internal val Trade.openedMs: Long get() = tradeTimeMs(openDate) ?: 0L
internal val Trade.closedMs: Long get() = closeDate?.let(::tradeTimeMs) ?: openedMs
