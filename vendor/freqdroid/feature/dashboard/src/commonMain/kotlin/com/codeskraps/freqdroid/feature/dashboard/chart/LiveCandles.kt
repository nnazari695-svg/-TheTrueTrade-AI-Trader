package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.timeframeMinutes

/*
 * FreqTrade sends a candle only once it has closed and the strategy has run on it, so the newest one
 * on the chart is up to a timeframe old. Until the next comes, the candles after it are made here
 * from the bot's current rate for the pair, which it has while a trade is open on it (`/status`).
 * They have the prices seen while the chart was open, so a wick can be missing, and no volume.
 */

/** How long a candle of [timeframe] is; null when that's unknown or not always the same (months). */
internal fun liveCandleMs(timeframe: String): Long? =
    if (timeframe.endsWith('M')) null else timeframeMinutes(timeframe)?.let { it * 60_000L }

/**
 * These live candles with [price], the pair's at [atMs]: in the candle it falls in, or a new one
 * that opens at the close before it. [last] is the bot's newest candle, fetched at [fetchedAtMs]. A
 * price with a candle missing before its own (the bot is late, or the chart was away) adds nothing:
 * the two would be drawn side by side as if nothing was between them.
 */
internal fun List<Candle>.withPrice(price: Double, atMs: Long, last: Candle, fetchedAtMs: Long, candleMs: Long): List<Candle> {
    val live = after(last, fetchedAtMs, candleMs)
    // Counted from the bot's own candle: a week doesn't start where the epoch's do.
    val opensAt = last.timestamp + (atMs - last.timestamp).floorDiv(candleMs) * candleMs
    val newest = live.lastOrNull() ?: last
    return when {
        opensAt == newest.timestamp && live.isNotEmpty() -> live.dropLast(1) + newest.at(price)
        // An exchange whose forming candle the bot sends too (and the demo bot): that one moves.
        opensAt == last.timestamp && live.isEmpty() && last.isFormingAt(fetchedAtMs, candleMs) -> listOf(last.at(price))
        opensAt == newest.timestamp + candleMs ->
            live + Candle(opensAt, newest.close, newest.close, newest.close, newest.close, volume = 0.0).at(price)
        else -> live
    }
}

/** These live candles without those the bot has sent since, [last] being its newest, fetched at [fetchedAtMs]. */
internal fun List<Candle>.after(last: Candle, fetchedAtMs: Long, candleMs: Long): List<Candle> {
    val kept = filter { it.timestamp > last.timestamp || (it.timestamp == last.timestamp && last.isFormingAt(fetchedAtMs, candleMs)) }
    val first = kept.firstOrNull() ?: return emptyList()
    return listOf(
        if (first.timestamp == last.timestamp) {
            last.copy(high = maxOf(last.high, first.high), low = minOf(last.low, first.low), close = first.close)
        } else {
            // It opened at the last price seen; now the real close is known.
            first.copy(open = last.close, high = maxOf(first.high, last.close), low = minOf(first.low, last.close))
        }
    ) + kept.drop(1)
}

private fun Candle.isFormingAt(ms: Long, candleMs: Long) = ms < timestamp + candleMs

private fun Candle.at(price: Double) = copy(high = maxOf(high, price), low = minOf(low, price), close = price)

/** How many of [live] come after the bot's [candles] (the first can be the bot's last one, moving). */
private fun added(candles: List<Candle>, live: List<Candle>): Int =
    candles.lastOrNull()?.let { last -> live.count { it.timestamp > last.timestamp } } ?: 0

/**
 * [candles] with the [live] ones at their end. As many go from the start: ChartLib goes back to the
 * newest candle when their number changes, which would undo the user's pan at each new candle.
 */
internal fun withLive(candles: List<Candle>, live: List<Candle>): List<Candle> {
    if (candles.isEmpty() || live.isEmpty()) return candles
    val added = added(candles, live)
    return (candles.dropLast(live.size - added) + live).drop(added)
}

/**
 * [indicatorData] for [withLive]'s candles. The strategy hasn't run on the added ones, so each line
 * stays at its last value, which is also what the chart's readouts show. Dots ([plot]'s scatter
 * columns) mark single candles, often a signal, and aren't repeated.
 */
internal fun withLive(
    indicatorData: Map<String, List<Double?>>, candles: List<Candle>, live: List<Candle>, plot: PlotConfig
): Map<String, List<Double?>> {
    val added = added(candles, live)
    if (added == 0) return indicatorData
    val dots = (listOf(plot.mainPlot) + plot.subplots.values)
        .flatMap { lines -> lines.filterValues { it.type == ChartType.SCATTER }.keys }.toSet()
    return indicatorData.mapValues { (column, values) ->
        val held = if (column in dots) null else values.lastOrNull()
        values.drop(added) + List(added) { held }
    }
}
