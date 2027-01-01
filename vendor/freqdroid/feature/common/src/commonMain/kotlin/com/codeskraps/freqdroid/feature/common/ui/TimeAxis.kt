package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.util.Civil
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.civil
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.daysFromCivil
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs

/** A label on a chart's time axis, at [at] (epoch ms). */
internal data class AxisTick(val at: Long, val label: String)

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

private val TIME_STEPS = listOf(1, 5, 10, 15, 30).map { it * MINUTE_MS } + listOf(1, 2, 3, 4, 6, 12).map { it * HOUR_MS }
private val DAY_STEPS = listOf(1L, 2L, 7L, 14L)
private val MONTH_STEPS = listOf(1L, 2L, 3L, 6L, 12L, 24L, 60L, 120L)

/** Days from the epoch (a Thursday) to its first Monday, so steps of weeks start on one. */
private const val FIRST_MONDAY = 4L

/** Wall clock in the zone from Settings, and back. */
private class WallClock(private val zone: DisplayTimeZone, private val offsetOf: (Long) -> Long) {
    private fun offset(epochMs: Long) = if (zone == DisplayTimeZone.UTC) 0L else offsetOf(epochMs)
    fun wall(epochMs: Long): Long = epochMs + offset(epochMs)
    fun epoch(wallMs: Long): Long = wallMs - offset(wallMs - offset(wallMs))
}

private fun Civil.month() = MONTHS[(month - 1).toInt()]
private fun Civil.date(withYear: Boolean) = "${month()} $day" + if (withYear) " $year" else ""
private fun Civil.time() =
    "${(secOfDay / 3600).toString().padStart(2, '0')}:${(secOfDay % 3600 / 60).toString().padStart(2, '0')}"

/** [labels] with the last one that's a time marked UTC, when the times are in UTC. */
private fun markUtc(labels: List<String>, zone: DisplayTimeZone): List<String> {
    val last = if (zone == DisplayTimeZone.UTC) labels.indexOfLast { ':' in it } else -1
    return labels.mapIndexed { i, label -> if (i == last) "$label UTC" else label }
}

/**
 * Labels for an axis spaced by time, from [startMs] to [endMs]: at round moments in [zone], as
 * close together as [fits] accepts, with at most [maxTicks].
 *
 * - Hours and minutes: "20:00", with midnight as its date ("Dec 16"). Without a midnight the first
 *   has the date too: "Dec 16, 09:00".
 * - Days and weeks (Mondays): "Dec 14", with the year where it changes.
 * - Months: "Oct", with January as its year ("2026").
 *
 * A first label outside this year has its year. An axis too short for any of them has its start.
 */
internal fun timeAxisTicks(
    startMs: Long,
    endMs: Long,
    zone: DisplayTimeZone,
    maxTicks: Int,
    offsetOf: (Long) -> Long = localUtcOffsetMs(),
    nowMs: Long = currentTimeMillis(),
    fits: (List<AxisTick>) -> Boolean
): List<AxisTick> {
    val clock = WallClock(zone, offsetOf)
    val from = clock.wall(startMs)
    val to = clock.wall(endMs)
    val thisYear = civil(clock.wall(nowMs)).year

    fun ticks(walls: List<Long>, label: (index: Int, at: Civil, previousYear: Long) -> String): List<AxisTick> {
        val civils = walls.map(::civil)
        val labels = civils.mapIndexed { i, c -> label(i, c, if (i == 0) thisYear else civils[i - 1].year) }
        return walls.map(clock::epoch).zip(markUtc(labels, zone), ::AxisTick).filter { it.at in startMs..endMs }
    }

    fun every(step: Long, anchor: Long = 0L): List<Long> {
        val first = -(anchor - from).floorDiv(step) * step + anchor
        return generateSequence(first) { it + step }.takeWhile { it <= to }.toList()
    }

    val candidates = sequence {
        for (step in TIME_STEPS) {
            if ((to - from) / step > maxTicks) continue
            val walls = every(step)
            val hasMidnight = walls.any { it.mod(DAY_MS) == 0L }
            yield(ticks(walls) { i, c, _ ->
                val date = c.date(withYear = c.year != thisYear)
                when {
                    c.secOfDay == 0L -> date
                    i == 0 && !hasMidnight -> "$date, ${c.time()}"
                    else -> c.time()
                }
            })
        }
        for (step in DAY_STEPS) {
            if ((to - from) / (step * DAY_MS) > maxTicks) continue
            val anchor = if (step % 7 == 0L) FIRST_MONDAY * DAY_MS else 0L
            yield(ticks(every(step * DAY_MS, anchor)) { _, c, previousYear -> c.date(withYear = c.year != previousYear) })
        }
        val firstMonth = civil(from).let { it.year * 12 + it.month - 1 }
        for (step in MONTH_STEPS) {
            if ((to - from) / (step * 28 * DAY_MS) > maxTicks * 2) continue
            val walls = generateSequence(firstMonth.floorDiv(step) * step) { it + step }
                .map { daysFromCivil(it.floorDiv(12L), it.mod(12L) + 1, 1) * DAY_MS }
                .dropWhile { it < from }.takeWhile { it <= to }.toList()
            yield(ticks(walls) { _, c, previousYear ->
                when {
                    c.month == 1L -> c.year.toString()
                    c.year != previousYear -> "${c.month()} ${c.year}"
                    else -> c.month()
                }
            })
        }
    }
    return candidates.firstOrNull { it.isNotEmpty() && fits(it) }
        ?: listOf(AxisTick(startMs, formatBotTime(startMs, zone, offsetOf = offsetOf, nowMs = nowMs)))
}

/**
 * Draws a time axis under a plot: a short mark at each tick and its label below, centred on it but
 * kept inside the plot's width. [ticksFor] gives the ticks for a limit and a check that labels
 * don't touch; [xOf] places one.
 */
internal fun DrawScope.drawTimeAxis(
    textMeasurer: TextMeasurer,
    style: TextStyle,
    markColor: Color,
    left: Float,
    right: Float,
    bottom: Float,
    xOf: (Long) -> Float,
    ticksFor: (maxTicks: Int, fits: (List<AxisTick>) -> Boolean) -> List<AxisTick>
) {
    val gap = 12.dp.toPx()
    fun labelLeft(tick: AxisTick, width: Int) =
        (xOf(tick.at) - width / 2f).coerceIn(left, (right - width).coerceAtLeast(left))

    val maxTicks = ((right - left) / 36.dp.toPx()).toInt().coerceAtLeast(1)
    val ticks = ticksFor(maxTicks) { candidate ->
        var end = Float.NEGATIVE_INFINITY
        candidate.all { tick ->
            val width = textMeasurer.measure(tick.label, style).size.width
            val start = labelLeft(tick, width)
            (start >= end + gap).also { end = start + width }
        }
    }
    for (tick in ticks) {
        val x = xOf(tick.at)
        drawLine(markColor, Offset(x, bottom), Offset(x, bottom + 3.dp.toPx()), strokeWidth = 1.dp.toPx())
        val measured = textMeasurer.measure(tick.label, style)
        drawText(measured, topLeft = Offset(labelLeft(tick, measured.size.width), bottom + 4.dp.toPx()))
    }
}
