package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.model.NoCandlesException

/*
 * A backtest's chart holds a part of the run and slides along it as the user pans, as a list does
 * with its rows: the next chunk is asked for before its end is in view, and what's far behind is let go.
 */

/** Candles left on a side of the view when more are asked for: twice what's in view, within these. */
private val AHEAD = 500..1_500

/**
 * Candles asked for at a time. FreqTrade takes about as long for 2,000 as for 500, so a fast drag is
 * kept ahead of with few, long requests.
 */
private const val CHUNK = 2_000

/** How many times longer a chunk gets while the server has nothing for it: a pair listed late, a hole in its data. */
private const val MAX_STRETCH = 16

/**
 * Asked for before the first candle wanted, and dropped: FreqTrade runs the strategy on what it was
 * asked for alone, so an average has no value, or another one, for the first of them. Long enough for
 * a 30-day one, whatever the timeframe.
 */
private const val WARM_UP_MS = 31 * 24 * 60 * 60_000L

/** In candles: enough for an SMA 200 of long ones, and no more of 1m than an answer can carry. */
private val WARM_UP_CANDLES = 200L..10_000L

internal val ChartRun.warmUpMs: Long get() = if (isPlain) 0L else (WARM_UP_MS / candleMs).coerceIn(WARM_UP_CANDLES) * candleMs

/** A part of the run to add at one end. */
internal data class RunChunk(val range: LongRange, val later: Boolean, val candles: Int)

/** What a backtest's chart holds: [candles] with what belongs to each, for the whole of [window]. */
internal data class HeldCandles(
    val window: LongRange,
    val candles: List<Candle>,
    val indicators: Map<String, List<Double?>> = emptyMap(),
    val annotations: List<ChartAnnotation> = emptyList()
)

/** [range]'s candles, their indicators worked out as in one long run ([warmUpMs]). */
internal suspend fun ChartRun.load(pair: String, range: LongRange, columns: List<String>): BacktestCandles {
    val answer = candles(pair, range.first - warmUpMs..range.last, columns)
    val result = answer.candles
    val from = result.candles.countBefore(range.first)
    if (from == result.candles.size) throw NoCandlesException("The server has no candles of $pair for this time.", 0)
    return answer.copy(
        candles = result.copy(
            candles = result.candles.drop(from),
            indicatorData = result.indicatorData.mapValues { it.value.drop(from) },
            annotations = result.annotations.filter { it.isIn(range) }
        )
    )
}

/**
 * The chunk [held] needs next with [view] on screen; null while there's enough on both sides, or no
 * more in the run. The shorter side first. [stretch] times as long after answers with nothing in them.
 */
internal fun ChartRun.nextChunk(held: HeldCandles, view: LongRange, stretch: Int): RunChunk? {
    if (held.candles.isEmpty()) return null
    val before = held.candles.countBefore(view.first)
    val after = held.candles.size - held.candles.countBefore(view.last + 1)
    val inView = held.candles.size - before - after
    val ahead = (2 * inView).coerceIn(AHEAD)
    val earlier = before < ahead && held.window.first > fromMs
    val later = after < ahead && held.window.last < toMs
    val length = CHUNK * stretch * candleMs
    return when {
        later && (!earlier || after <= before) ->
            RunChunk(held.window.last + 1_000..minOf(held.window.last + length, toMs), later = true, candles = CHUNK)
        earlier -> RunChunk(maxOf(held.window.first - length, fromMs)..held.window.first - 1_000, later = false, candles = CHUNK)
        else -> null
    }
}

internal fun nextStretch(stretch: Int) = minOf(stretch * 2, MAX_STRETCH)

/** The window with nothing found in [chunk]: it isn't asked for again. */
internal fun HeldCandles.withNothingIn(chunk: RunChunk) =
    copy(window = if (chunk.later) window.first..chunk.range.last else chunk.range.first..window.last)

/** With [found] added for [chunk], and the candles far from [view] on the other side let go. */
internal fun HeldCandles.with(found: HeldCandles, chunk: RunChunk, view: LongRange): HeldCandles {
    // Only what's new, and of a stretched chunk no more than one: the part next to these.
    val fresh = if (chunk.later) {
        found.slice(found.candles.countBefore(candles.last().timestamp + 1), found.candles.size)
            .let { if (it.candles.size > chunk.candles) it.slice(0, chunk.candles) else it.copy(window = it.window.first..chunk.range.last) }
    } else {
        found.slice(0, found.candles.countBefore(candles.first().timestamp))
            .let { if (it.candles.size > chunk.candles) it.slice(it.candles.size - chunk.candles, it.candles.size) else it.copy(window = chunk.range.first..it.window.last) }
    }
    if (fresh.candles.isEmpty()) return withNothingIn(chunk)
    val (left, right) = if (chunk.later) this to fresh else fresh to this
    val joined = HeldCandles(
        left.window.first..right.window.last,
        left.candles + right.candles,
        (left.indicators.keys + right.indicators.keys).associateWith { left.column(it) + right.column(it) },
        (left.annotations + right.annotations).distinct()
    )
    val before = joined.candles.countBefore(view.first)
    val after = joined.candles.countBefore(view.last + 1)
    // More than what's kept ahead, so letting go never means asking for it again.
    val keep = 2 * (2 * (after - before)).coerceIn(AHEAD)
    return if (chunk.later) joined.slice((before - keep).coerceAtLeast(0), joined.candles.size)
    else joined.slice(0, (after + keep).coerceAtMost(joined.candles.size))
}

private fun HeldCandles.column(name: String): List<Double?> = indicators[name] ?: List(candles.size) { null }

/** The candles from place [from] to before [to]. An end that isn't cut keeps the window's. */
private fun HeldCandles.slice(from: Int, to: Int): HeldCandles {
    if (from == 0 && to == candles.size) return this
    if (from >= to) return HeldCandles(window, emptyList())
    val kept = candles.subList(from, to).toList()
    val span = (if (from == 0) window.first else kept.first().timestamp)..(if (to == candles.size) window.last else kept.last().timestamp)
    return HeldCandles(span, kept, indicators.mapValues { it.value.subList(from, to).toList() }, annotations.filter { it.isIn(span) })
}

private fun ChartAnnotation.isIn(span: LongRange): Boolean {
    val (start, end) = when (this) {
        is ChartAnnotation.Area -> startMs to endMs
        is ChartAnnotation.Line -> startMs to endMs
        is ChartAnnotation.Point -> xMs to xMs
    }
    return (start ?: span.first) <= span.last && (end ?: span.last) >= span.first
}

/** How many open before [ms]. */
private fun List<Candle>.countBefore(ms: Long): Int = binarySearchBy(ms) { it.timestamp }.let { if (it >= 0) it else -it - 1 }
