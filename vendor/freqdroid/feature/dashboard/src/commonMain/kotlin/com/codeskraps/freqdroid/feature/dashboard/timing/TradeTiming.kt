package com.codeskraps.freqdroid.feature.dashboard.timing

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.math.abs
import kotlin.math.ln

/** What Timing's bars show: the trades' profit added up, or the average of their profit percentages. */
enum class TimingMode(val label: String) { TOTAL("Total"), AVERAGE("Avg %") }

/** Fewer trades than this make an average mostly chance: its bar is faded. */
internal const val FEW_TRADES = 5

/** The closed trades that opened in one hour of the day or on one weekday, or were held as long. */
data class TimingBucket(
    val count: Int = 0,
    val wins: Int = 0,
    val profit: Double = 0.0,
    /** The trades' profit ratios added up, for [avgProfitPct]. */
    val profitRatioSum: Double = 0.0,
) {
    val winRatePct: Double get() = if (count > 0) wins * 100.0 / count else 0.0

    /** The average trade's profit in percent of its own stake, so stakes and currencies don't weigh in. */
    val avgProfitPct: Double get() = if (count > 0) profitRatioSum * 100.0 / count else 0.0

    /** The bar's height in [mode]. */
    fun value(mode: TimingMode): Double = if (mode == TimingMode.TOTAL) profit else avgProfitPct

    /** Too few trades for what [mode] shows to say much. */
    fun isFaint(mode: TimingMode): Boolean = mode == TimingMode.AVERAGE && count in 1 until FEW_TRADES

    internal fun plus(trade: Trade): TimingBucket = TimingBucket(
        count = count + 1,
        wins = wins + if (trade.profitRatio >= 0.0) 1 else 0,
        profit = profit + trade.profitAbs,
        profitRatioSum = profitRatioSum + trade.profitRatio,
    )
}

/**
 * [byHour]: 24 buckets, 00:00 first. [byWeekday]: 7, Monday first. [byHeld]: shortest first,
 * one per [heldLabels]; empty when no trade has a close date.
 */
data class TradeTiming(
    val byHour: List<TimingBucket>,
    val byWeekday: List<TimingBucket>,
    val byHeld: List<TimingBucket> = emptyList(),
    val heldLabels: List<String> = emptyList(),
)

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

/** Durations a time-held bucket edge snaps to, in minutes: 1m up to 30d. */
private val NICE_EDGES_MIN = listOf(
    1L, 2L, 5L, 10L, 15L, 30L, 60L, 120L, 240L, 480L, 720L,
    1440L, 2880L, 4320L, 10080L, 20160L, 43200L,
)

/** At most this many time-held buckets; fewer when the trades' times bunch up. */
internal const val HELD_MAX_BUCKETS = 6

/**
 * Bucket edges (ms) for [heldMs]: the trades' quantiles at 1/n … (n-1)/n, each snapped to the
 * nearest [NICE_EDGES_MIN] step (in log terms), deduplicated, and kept only where a trade falls
 * on each side. A bucket runs from its lower edge up to, not including, the next. Empty when all
 * trades fall in one bucket. No bucket is left empty.
 */
internal fun heldEdges(heldMs: List<Long>, buckets: Int = HELD_MAX_BUCKETS): List<Long> {
    if (heldMs.size < 2) return emptyList()
    val sorted = heldMs.sorted()
    val min = sorted.first()
    val max = sorted.last()
    val edges = (1 until buckets)
        .map { k -> snapToNice(sorted[(k * sorted.size / buckets).coerceAtMost(sorted.lastIndex)]) }
        .distinct()
        .filter { it in (min + 1)..max }
        .sorted()
        .toMutableList()
    // Snapping can leave a bucket between two edges with no trade: merge it into the next.
    var i = 1
    while (i < edges.size) {
        val lo = edges[i - 1]
        val hi = edges[i]
        if (sorted.none { it in lo until hi }) edges.removeAt(i) else i++
    }
    return edges
}

private fun snapToNice(ms: Long): Long {
    val minutes = (ms.toDouble() / MINUTE_MS).coerceAtLeast(0.5)
    val best = NICE_EDGES_MIN.minBy { abs(ln(it.toDouble()) - ln(minutes)) }
    return best * MINUTE_MS
}

/** "<5m", "5–30m", "30m–2h", "1–3d", "≥1w"; "All" for a single bucket. */
internal fun heldLabels(edges: List<Long>): List<String> {
    if (edges.isEmpty()) return listOf("All")
    return List(edges.size + 1) { i ->
        when (i) {
            0 -> "<${fmtDuration(edges[0])}"
            edges.size -> "≥${fmtDuration(edges.last())}"
            else -> rangeLabel(edges[i - 1], edges[i])
        }
    }
}

private fun rangeLabel(from: Long, to: Long): String {
    val (fromN, fromU) = durationParts(from)
    val (toN, toU) = durationParts(to)
    return if (fromU == toU) "$fromN–$toN$toU" else "$fromN$fromU–$toN$toU"
}

internal fun fmtDuration(ms: Long): String = durationParts(ms).let { (n, u) -> "$n$u" }

private fun durationParts(ms: Long): Pair<Long, String> = when {
    ms >= 7 * DAY_MS && ms % (7 * DAY_MS) == 0L -> ms / (7 * DAY_MS) to "w"
    ms >= DAY_MS && ms % DAY_MS == 0L -> ms / DAY_MS to "d"
    ms >= HOUR_MS && ms % HOUR_MS == 0L -> ms / HOUR_MS to "h"
    else -> ms / MINUTE_MS to "m"
}

/**
 * [closed] grouped by the hour and weekday each trade opened, in wall time: [wallOf] turns the
 * UTC open time into the display zone's (identity for UTC). A win is a profit ratio of 0 or
 * more, as FreqTrade's `/profit` counts it. Trades whose open date doesn't parse are left out.
 * [TradeTiming.byHeld] also needs the close date; a trade without one is left out of it. Its
 * buckets follow the trades' own times held ([heldEdges]): a scalper's split into minutes, a
 * swing bot's into days.
 */
fun tradeTiming(closed: List<Trade>, wallOf: (Long) -> Long): TradeTiming {
    val hours = MutableList(24) { TimingBucket() }
    val days = MutableList(7) { TimingBucket() }
    val heldTrades = mutableListOf<Pair<Long, Trade>>()
    for (trade in closed) {
        val openMs = parseDateToEpochMs(trade.openDate) ?: continue
        val wall = wallOf(openMs)
        val hour = (wall.mod(DAY_MS) / HOUR_MS).toInt()
        // 1970-01-01, epoch day 0, was a Thursday: Monday is 0.
        val weekday = (wall.floorDiv(DAY_MS) + 3).mod(7L).toInt()
        hours[hour] = hours[hour].let { it.plus(trade) }
        days[weekday] = days[weekday].let { it.plus(trade) }
        val closeMs = trade.closeDate?.let { parseDateToEpochMs(it) } ?: continue
        heldTrades += (closeMs - openMs).coerceAtLeast(0L) to trade
    }
    if (heldTrades.isEmpty()) return TradeTiming(hours, days)
    val edges = heldEdges(heldTrades.map { it.first })
    val held = MutableList(edges.size + 1) { TimingBucket() }
    for ((heldMs, trade) in heldTrades) {
        val b = edges.indexOfFirst { heldMs < it }.let { if (it < 0) edges.size else it }
        held[b] = held[b].let { it.plus(trade) }
    }
    return TradeTiming(hours, days, held, heldLabels(edges))
}
