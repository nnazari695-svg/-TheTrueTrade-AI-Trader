package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.indicatorsOf
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.timeframeMinutes

/*
 * What of a chart goes with it to another timeframe or pair (ChartCandles).
 */

/** A second chart's candles are this many of the first's: an hour next to 15 minutes, say. */
private const val LONGER = 4

/** What a second chart starts on beside [first]: the pair's candles the strategy reads, else ones clearly longer. */
internal fun List<ChartCandles>.besides(first: ChartState): ChartCandles {
    val ofPair = filter { it.isOwnPair && it != first.other }
    val least = (timeframeMinutes(first.timeframe) ?: 0) * LONGER
    return ofPair.firstOrNull { it.isStrategys }
        ?: ofPair.firstOrNull { (timeframeMinutes(it.timeframe) ?: 0) >= least }
        ?: ofPair.lastOrNull() ?: this[0]
}

/** Below, the few there are would be blocks: 100 candles of 5m are 8 of 1h. */
private const val FEWEST_CANDLES = 40f

private const val MOST_CANDLES = 500f

/** How many candles of [to] are as long as [visible] of [from], within what reads as a chart. */
internal fun sameSpan(visible: Float?, from: String, to: String): Float? {
    val ratio = (timeframeMinutes(from) ?: return null).toFloat() / (timeframeMinutes(to) ?: return null)
    return ((visible ?: 100f) * ratio).coerceIn(FEWEST_CANDLES, MOST_CANDLES)
}

/**
 * These indicators as [other] has them, in the same places and colours: its own "rsi_1h" where the
 * chart has "rsi", and those of its own the chart already has. Another of the bot's pairs has them all.
 */
internal fun PlotConfig.carriedTo(other: ChartCandles, columns: List<String>): PlotConfig {
    if (other.isAnalysed) return this
    val group = other.group ?: return PlotConfig(name = "")
    val its = indicatorsOf(group, columns)
    fun Map<String, IndicatorConfig>.carried(): Map<String, IndicatorConfig> =
        entries.mapNotNull { (column, config) -> (its[column] ?: column.takeIf { it in its.values })?.let { it to config } }.toMap()
    return copy(
        mainPlot = mainPlot.carried(),
        subplots = subplots.mapValues { it.value.carried() }.filterValues { it.isNotEmpty() }
    )
}

/** This trade with its moments at the opening of the candle each is in, where there is one. */
internal fun ChartTrade.on(candles: List<Candle>, timeframe: String): ChartTrade {
    val candleMs = (timeframeMinutes(timeframe) ?: return this) * 60_000L
    fun Long.opened(): Long {
        val at = candles.binarySearchBy(this) { it.timestamp }
        return candles.getOrNull(if (at >= 0) at else -at - 2)?.timestamp?.takeIf { this < it + candleMs } ?: this
    }
    return copy(
        openTimestampMs = openTimestampMs.opened(),
        closeTimestampMs = closeTimestampMs?.opened(),
        orders = orders.map { it.copy(timestampMs = it.timestampMs.opened()) }
    )
}
