package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.ColumnGroup
import com.codeskraps.freqdroid.domain.chart.columnGroups
import com.codeskraps.freqdroid.domain.chart.inMenuOrder
import com.codeskraps.freqdroid.domain.chart.name
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

/*
 * FreqTrade repeats a strategy's 1h candle on each of its 5m rows, from the row that closes with it: a
 * strategy sees it only once it's over. Its date column still says when it opened, so the candles are
 * rebuilt there, one per date. Any longer ones are made of a pair's own.
 */

/** What one has to be drawn. */
internal val INFORMATIVE_CANDLE = listOf("date", "open", "high", "low", "close")

/** FreqTrade gives what it holds: about 1,000, or more for a strategy that starts further back. */
internal const val ALL_CANDLES = 100_000

/** Fewer are no chart: a bot on 5m holds 22 of 4h. */
private const val MIN_CANDLES = 25

private const val MINUTE_MS = 60_000L

/** The same market's close, but for rounding. */
private const val SAME_PRICE = 0.0005

/** A group's candle and the row it first came with. */
private class Informative(val candle: Candle, val row: Int)

private fun PairCandlesDto.informatives(group: ColumnGroup): List<Informative> {
    fun at(name: String) = columns.indexOf(group.column(name))
    val (date, open, high, low) = INFORMATIVE_CANDLE.map(::at)
    val close = at("close")
    val volume = at("volume")
    if (minOf(date, open, high, low, close) < 0) return emptyList()
    val found = mutableListOf<Informative>()
    data.forEachIndexed { i, row ->
        val opensAt = row.ms(date) ?: return@forEachIndexed
        if (found.isNotEmpty() && opensAt <= found.last().candle.timestamp) return@forEachIndexed
        found += Informative(
            Candle(
                opensAt, row.number(open) ?: return@forEachIndexed, row.number(high) ?: return@forEachIndexed,
                row.number(low) ?: return@forEachIndexed, row.number(close) ?: return@forEachIndexed, row.number(volume) ?: 0.0
            ), i
        )
    }
    return found
}

private fun JsonArray.number(index: Int): Double? = (getOrNull(index) as? JsonPrimitive)?.doubleOrNull

private fun JsonArray.ms(index: Int): Long? =
    (getOrNull(index) as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.let(::parseAnnotationDateToMs) }

/** The timeframes made of shorter candles. */
private val LONGER_TIMEFRAMES = listOf("5m", "15m", "30m", "1h", "2h", "4h", "8h", "12h", "1d", "1w")

private const val WEEK_MS = 7 * 1_440 * MINUTE_MS

/** Monday, 5 January 1970: exchanges' weeks start on one, where the epoch's start on a Thursday. */
private const val FIRST_MONDAY_MS = 4 * 1_440 * MINUTE_MS

/**
 * What else a chart of [pair] can show: what the strategy merged into its candles, the bot's other pairs
 * ([whitelist]), and longer candles made of its own or theirs. Every pair is taken to be held as far back.
 */
internal fun PairCandlesDto.toOtherCandles(pair: String, whitelist: List<String>): List<ChartCandles> {
    val merged = toInformatives(pair)
    val longer = LONGER_TIMEFRAMES.filter { isMadeOfThese(it) && kept(Int.MAX_VALUE, it) >= MIN_CANDLES }
    val made = (listOf(pair) + (whitelist - pair).distinct()).flatMap { of ->
        val isOwn = of == pair
        // The strategy's have its indicators.
        val there = merged.filter { if (isOwn) it.isOwnPair else !it.isOwnPair && it.pair.isNotEmpty() && it.group?.name()?.fits(of) == true }
            .map { it.timeframe }
        (if (isOwn) emptyList() else listOf(ChartCandles(of, timeframe, isOwnPair = false, isStrategys = false, isAnalysed = true))) +
            (longer - there.toSet()).map { ChartCandles(of, it, isOwn, isStrategys = false) }
    }
    return (merged + made).inMenuOrder()
}

private fun PairCandlesDto.isMadeOfThese(longer: String): Boolean {
    val own = timeframeMinutes(timeframe) ?: return false
    val its = timeframeMinutes(longer) ?: return false
    return its > own && its % own == 0
}

/** These as [longer] candles, one of [LONGER_TIMEFRAMES]: the first is whole, the last can be forming. */
internal fun PairCandlesDto.toLongerCandles(longer: String): CandleResult {
    val length = requireNotNull(timeframeMinutes(longer)) * MINUTE_MS
    val from = if (length == WEEK_MS) FIRST_MONDAY_MS else 0L
    val own = toCandles()
    val all = own.groupBy { from + (it.timestamp - from).floorDiv(length) * length }
        // The bot holds only the end of the first.
        .filterKeys { it >= (own.firstOrNull()?.timestamp ?: 0L) }
        .map { (opensAt, its) -> its.asOne(opensAt) }
    return CandleResult(timeframe = longer, candles = all.takeLast(kept(all.size, longer)))
}

private fun List<Candle>.asOne(opensAt: Long) =
    Candle(opensAt, first().open, maxOf { it.high }, minOf { it.low }, last().close, sumOf { it.volume })

/** The candles merged into [pair]'s that are enough for a chart, each pair and timeframe once. */
internal fun PairCandlesDto.toInformatives(pair: String): List<ChartCandles> {
    val closeAt = columns.indexOf("close")
    return columnGroups(columns).mapNotNull { group ->
        val all = informatives(group)
        val name = group.name()
        val timeframe = timeframeOf(all, name.timeframe) ?: return@mapNotNull null
        if (kept(all.size, timeframe) < MIN_CANDLES) return@mapNotNull null
        // A name can leave the pair out ("{column}_{timeframe}" of another asset), so the prices say it: a
        // candle closes with the row it comes with. The first can have come with any row before these.
        val closes = all.drop(1).mapNotNull { of -> data[of.row].number(closeAt)?.let { it to of.candle.close } }
        val isOwn = name.fits(pair) && closes.count { (own, its) -> abs(own - its) <= own * SAME_PRICE } * 2 > closes.size
        ChartCandles(if (isOwn) pair else name.pair, timeframe, isOwn, group = group)
    }
        // Its own 1h can be there again as BTC's.
        .sortedBy { requireNotNull(it.group).prefix.length }.distinctBy { it.pair to it.timeframe }
        .filter { !it.isOwnPair || it.timeframe != timeframe }
        .inMenuOrder()
}

/** The [named] one when the dates agree, else what they're apart. */
private fun timeframeOf(all: List<Informative>, named: String?): String? {
    val apart = all.zipWithNext { a, b -> b.candle.timestamp - a.candle.timestamp }.minOrNull() ?: return named
    if (named != null && (named.endsWith('M') || timeframeMinutes(named)?.let { it * MINUTE_MS } == apart)) return named
    val minutes = apart / MINUTE_MS
    return when {
        minutes <= 0L || apart % MINUTE_MS != 0L -> null
        minutes % 10_080 == 0L -> "${minutes / 10_080}w"
        minutes % 1_440 == 0L -> "${minutes / 1_440}d"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes}m"
    }
}

/**
 * How many of [found] candles to show: as many as always fit in the rows. One more or less fits as the
 * hour goes by, and ChartLib goes back to the newest candle when their number changes.
 */
private fun PairCandlesDto.kept(found: Int, timeframe: String): Int {
    val own = timeframeMinutes(this.timeframe) ?: return found
    val its = timeframeMinutes(timeframe) ?: return found
    return minOf(found.toLong(), data.size.toLong() * own / its).toInt()
}

/** [of] as candles of their own, with [indicators]. On the chart's own pair up to now: see [forming]. */
internal fun PairCandlesDto.toInformativeCandles(of: ChartCandles, indicators: List<String>): CandleResult {
    val all = informatives(requireNotNull(of.group))
    val forming = if (of.isOwnPair) forming(all.lastOrNull()?.candle, of.timeframe) else emptyList()
    val drop = all.size + forming.size - kept(all.size + forming.size, of.timeframe)
    return CandleResult(
        timeframe = of.timeframe,
        candles = (all.map { it.candle } + forming).drop(drop),
        indicatorData = indicators.filter { it in columns }.associateWith { column ->
            val at = columns.indexOf(column)
            // The strategy has no value for the one still forming.
            (all.map { data[it.row].number(at) } + forming.map { null }).drop(drop)
        }
    )
}

/** What the strategy's own candles say came after [last]: the candle not over yet, and one over that isn't merged yet. */
private fun PairCandlesDto.forming(last: Candle?, timeframe: String): List<Candle> {
    // Months aren't all as long.
    if (last == null || timeframe.endsWith('M')) return emptyList()
    val length = (timeframeMinutes(timeframe) ?: return emptyList()) * MINUTE_MS
    return toCandles().filter { it.timestamp >= last.timestamp + length }
        .groupBy { last.timestamp + (it.timestamp - last.timestamp) / length * length }
        .map { (opensAt, own) -> own.asOne(opensAt) }
}
