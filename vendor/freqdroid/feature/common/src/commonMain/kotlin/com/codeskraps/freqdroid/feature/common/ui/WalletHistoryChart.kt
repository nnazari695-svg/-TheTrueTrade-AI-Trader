package com.codeskraps.freqdroid.feature.common.ui

import kotlin.math.log10
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import kotlin.math.ceil
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.hslToColor
import com.codeskraps.freqdroid.feature.common.theme.toHsl
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * One bot's wallet history line. [startingBalance] is drawn as a dashed level in the line's colour when it's in range,
 * as FreqUI does: the first value of the bot's whole history, also when [points] are only a part.
 */
data class WalletSeries(
    val label: String,
    val color: Color,
    val points: List<WalletChartPoint>,
    val startingBalance: Double? = null,
    /**
     * The last of [points] is the balance now, not one the bot recorded: the line to it is dashed,
     * as Cumulative's step for the open trades.
     */
    val endsLive: Boolean = false
)

/** A single point in a wallet history series. */
data class WalletChartPoint(
    val timestampMs: Long,
    val totalQuote: Double
)

/**
 * Multi-line chart of wallet balance over time, one line per bot.
 *
 * @param series one entry per bot
 * @param captureStartMs optional vertical marker (drawn dashed) for FreqTrade's wallet-history
 *        capture start. Points before this date are best-effort historical backfill.
 * @param stakeCurrency shown next to Y-axis values, e.g. "USDT"
 * @param windowStartMs/windowEndMs optional inclusive ms bounds; when both non-null, restricts the
 *        plotted range and rescales axes to that window.
 * @param zeroLine marks 0 when it's in range: for lines that are profits rather than balances.
 * @param areAmounts false for percentages, which stay readable while amounts are hidden.
 * @param minLeft the least room for the Y-axis labels, to line up with a chart under this one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalletHistoryChart(
    series: List<WalletSeries>,
    captureStartMs: Long?,
    stakeCurrency: String,
    modifier: Modifier = Modifier,
    windowStartMs: Long? = null,
    windowEndMs: Long? = null,
    minLeft: Dp = 0.dp,
    zeroLine: Boolean = false,
    areAmounts: Boolean = true
) {
    Column(modifier = modifier) {
        // Legend
        if (series.size > 1) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                series.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(s.color)
                        )
                        Text(
                            text = s.label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
        WalletHistoryCanvas(
            series = series,
            captureStartMs = captureStartMs,
            stakeCurrency = stakeCurrency,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            minLeft = minLeft,
            zeroLine = zeroLine,
            areAmounts = areAmounts,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun WalletHistoryCanvas(
    series: List<WalletSeries>,
    captureStartMs: Long?,
    stakeCurrency: String,
    windowStartMs: Long?,
    windowEndMs: Long?,
    minLeft: Dp,
    zeroLine: Boolean,
    areAmounts: Boolean,
    modifier: Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val zone = rememberDisplayTimeZone()
    val labelStyle = TextStyle(fontSize = 9.sp)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val zeroColor = MaterialTheme.colorScheme.outline
    val markerColor = MaterialTheme.colorScheme.primary
    val labelBackground = MaterialTheme.colorScheme.surface

    Canvas(modifier = modifier) {
        val nonEmpty = series.filter { it.points.isNotEmpty() }
        if (nonEmpty.isEmpty()) return@Canvas

        // Apply optional window: restrict points to the slot range chosen via the slider.
        val windowed = if (windowStartMs != null && windowEndMs != null && windowStartMs <= windowEndMs) {
            nonEmpty.map { s ->
                val shown = s.points.filter { it.timestampMs in windowStartMs..windowEndMs }
                s.copy(points = shown, endsLive = s.endsLive && shown.lastOrNull() == s.points.last())
            }.filter { it.points.isNotEmpty() }
        } else {
            nonEmpty
        }
        if (windowed.isEmpty()) return@Canvas

        val allPoints = windowed.flatMap { it.points }
        val xMin = if (windowStartMs != null && windowEndMs != null) windowStartMs else allPoints.minOf { it.timestampMs }
        val xMax = if (windowStartMs != null && windowEndMs != null) windowEndMs else allPoints.maxOf { it.timestampMs }
        val xSpan = (xMax - xMin).coerceAtLeast(1L)

        // Fitted to the lines, so a window far from the start isn't squashed against its level:
        // a starting balance's level shows when it's in range.
        val yValues = allPoints.map { it.totalQuote }
        val rawYMin = yValues.min()
        val rawYMax = yValues.max()
        val padding = ((rawYMax - rawYMin).takeIf { it > 0 } ?: rawYMax.takeIf { it != 0.0 } ?: 1.0) * 0.05
        val yMin = rawYMin - padding
        val yMax = rawYMax + padding
        val ySpan = (yMax - yMin).let { if (it == 0.0) 1.0 else it }

        val gridCount = 5
        val yLabels = formatYLabels(List(gridCount + 1) { i -> yMin + ySpan * i / gridCount }).map {
            textMeasurer.measure(if (areAmounts) maskAmount(it) else "$it%", labelStyle.copy(color = onSurfaceVariant))
        }
        val margins = ChartMargins(yLabels, labelGap = 4.dp.toPx())

        val chartLeft = maxOf(margins.left, minLeft.toPx())
        val chartRight = size.width - margins.right
        val chartTop = margins.top
        val chartBottom = size.height - margins.bottom
        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        if (chartW <= 0f || chartH <= 0f) return@Canvas

        fun xToPx(ts: Long): Float =
            chartLeft + ((ts - xMin).toDouble() / xSpan * chartW).toFloat()

        fun yToPx(v: Double): Float =
            (chartBottom - ((v - yMin) / ySpan * chartH)).toFloat()

        // Y grid + labels
        for (i in 0..gridCount) {
            val frac = i.toFloat() / gridCount
            val y = chartBottom - frac * chartH

            drawLine(
                color = gridColor,
                start = Offset(chartLeft, y),
                end = Offset(chartRight, y),
                strokeWidth = 0.5.dp.toPx()
            )

            val measured = yLabels[i]
            drawText(
                measured,
                topLeft = Offset(
                    chartLeft - measured.size.width - 4.dp.toPx(),
                    y - measured.size.height / 2f
                )
            )
        }

        if (zeroLine && 0.0 in yMin..yMax) {
            drawLine(zeroColor, Offset(chartLeft, yToPx(0.0)), Offset(chartRight, yToPx(0.0)), 1.dp.toPx())
        }

        // Left axis border
        drawLine(
            color = gridColor,
            start = Offset(chartLeft, chartTop),
            end = Offset(chartLeft, chartBottom),
            strokeWidth = 1.dp.toPx()
        )

        // X axis labels
        drawTimeAxis(
            textMeasurer = textMeasurer,
            style = labelStyle.copy(color = onSurfaceVariant),
            markColor = gridColor,
            left = chartLeft,
            right = chartRight,
            bottom = chartBottom,
            xOf = ::xToPx
        ) { maxTicks, fits -> timeAxisTicks(xMin, xMax, zone, maxTicks, fits = fits) }

        // Capture-start marker (vertical dashed line)
        if (captureStartMs != null && captureStartMs in xMin..xMax) {
            val markerX = xToPx(captureStartMs)
            drawDashedLine(
                color = markerColor,
                start = Offset(markerX, chartTop),
                end = Offset(markerX, chartBottom),
                strokePx = 1.5.dp.toPx(),
                dashPx = 6.dp.toPx(),
                gapPx = 4.dp.toPx()
            )
        }

        // Starting balance per series: a dashed level, labelled when there's only one line.
        for (s in windowed) {
            val start = s.startingBalance?.takeIf { it in yMin..yMax } ?: continue
            val y = yToPx(start)
            drawDashedLine(
                color = s.color.copy(alpha = 0.6f),
                start = Offset(chartLeft, y),
                end = Offset(chartRight, y),
                strokePx = 1.dp.toPx(),
                dashPx = 4.dp.toPx(),
                gapPx = 3.dp.toPx()
            )
        }

        // Lines per series
        val strokePx = 2.dp.toPx()
        val seriesXy = windowed.map { s ->
            s.points.sortedBy { it.timestampMs }.map { Offset(xToPx(it.timestampMs), yToPx(it.totalQuote)) }
        }
        for ((s, xy) in windowed.zip(seriesXy)) {
            val recorded = if (s.endsLive) xy.size - 1 else xy.size
            for (i in 1 until recorded) {
                drawLine(
                    color = s.color,
                    start = xy[i - 1],
                    end = xy[i],
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
            if (s.endsLive && xy.size > 1) {
                drawDashedLine(s.color, xy[xy.size - 2], xy.last(), strokePx, dashPx = 4.dp.toPx(), gapPx = 4.dp.toPx())
            }
            // Tiny dot at the latest point only — keeps dense daily series readable
            xy.lastOrNull()?.let { drawCircle(s.color, 3.dp.toPx(), it) }
        }

        // The starting balance's label, on top of the line: at the end (left or right) where the line
        // is furthest from it (an Equity line starts at the starting balance, so usually the right),
        // over a patch of the background so it stays readable where the line still crosses it.
        val solid = windowed.withIndex().singleOrNull()
        val start = solid?.value?.startingBalance?.takeIf { it in yMin..yMax }
        if (start != null) {
            val y = yToPx(start)
            val measured = textMeasurer.measure("Starting balance", labelStyle.copy(color = onSurfaceVariant))
            val pad = 2.dp.toPx()
            val w = measured.size.width.toFloat()
            val h = measured.size.height.toFloat()
            // Above the level unless that would leave the chart.
            val ly = (y - h - pad).let { if (it >= chartTop) it else y + pad }
            val leftX = chartLeft + 4.dp.toPx()
            val rightX = chartRight - w - 4.dp.toPx()
            val xy = seriesXy[solid.index]
            // How far the line comes to the label's box: 0 when it crosses it, otherwise the
            // vertical gap, over the segments that pass through the box's x range.
            fun clearance(lx: Float): Float {
                val x0 = lx - pad
                val x1 = lx + w + pad
                var best = Float.MAX_VALUE
                for (i in 1 until xy.size) {
                    val a = xy[i - 1]
                    val b = xy[i]
                    val sx0 = maxOf(minOf(a.x, b.x), x0)
                    val sx1 = minOf(maxOf(a.x, b.x), x1)
                    if (sx0 > sx1) continue
                    fun yAt(x: Float) = if (b.x == a.x) a.y else a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x)
                    val ya = yAt(sx0)
                    val yb = yAt(sx1)
                    val top = minOf(ya, yb)
                    val bottom = maxOf(ya, yb)
                    val gap = when {
                        bottom < ly -> ly - bottom
                        top > ly + h -> top - (ly + h)
                        else -> 0f
                    }
                    best = minOf(best, gap)
                }
                return best
            }
            val lx = if (clearance(rightX) > clearance(leftX)) rightX else leftX
            drawRoundRect(
                color = labelBackground.copy(alpha = 0.85f),
                topLeft = Offset(lx - pad, ly),
                size = Size(w + 2 * pad, h),
                cornerRadius = CornerRadius(pad, pad)
            )
            drawText(measured, topLeft = Offset(lx, ly))
        }
    }
}

private fun DrawScope.drawDashedLine(
    color: Color,
    start: Offset,
    end: Offset,
    strokePx: Float,
    dashPx: Float,
    gapPx: Float
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = sqrt(dx * dx + dy * dy)
    if (len == 0f) return
    val ux = dx / len
    val uy = dy / len
    var pos = 0f
    var drawing = true
    while (pos < len) {
        val segLen = if (drawing) dashPx else gapPx
        val segEnd = (pos + segLen).coerceAtMost(len)
        if (drawing) {
            drawLine(
                color = color,
                start = Offset(start.x + ux * pos, start.y + uy * pos),
                end = Offset(start.x + ux * segEnd, start.y + uy * segEnd),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
        pos = segEnd
        drawing = !drawing
    }
}

/**
 * The y axis' tick labels, short ("1.1k") when that tells every tick apart. When it doesn't (a
 * narrow range around 1,000: "1.1k" three times), each tick in full, with as many decimals as the
 * step between ticks needs: "962", "1004", "1046".
 */
internal fun formatYLabels(values: List<Double>): List<String> {
    val short = values.map(::formatYLabel)
    if (short.distinct().size == short.size) return short
    val step = values.zipWithNext { a, b -> abs(b - a) }.filter { it > 0 }.minOrNull() ?: return short
    var decimals = ceil(-log10(step)).toInt().coerceIn(0, 6)
    while (true) {
        val full = values.map { formatDecimal(it, decimals) }
        if (full.distinct().size == full.size || decimals == 6) return full
        decimals++
    }
}

private fun formatYLabel(value: Double): String {
    val a = abs(value)
    return when {
        a >= 1_000_000 -> "${(value / 1_000_000).roundTo1()}M"
        a >= 10_000 -> "${(value / 1000).toInt()}k"
        a >= 1_000 -> "${(value / 1000.0).roundTo1()}k"
        a >= 10 -> value.toInt().toString()
        else -> value.roundTo2().toString()
    }
}

/**
 * Generates [count] visually distinct colors by rotating around the HSL hue wheel,
 * starting from [seedColor]. Used to color one line per bot.
 */
fun walletSeriesPalette(seedColor: Color, count: Int): List<Color> {
    if (count <= 0) return emptyList()
    val (seedH, seedS, seedL) = seedColor.toHsl()
    val s = seedS.coerceAtLeast(0.55f)
    val l = seedL.coerceIn(0.45f, 0.65f)
    val step = 360f / count
    return List(count) { i ->
        val h = (seedH + i * step) % 360f
        hslToColor(h, s, l)
    }
}
