package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

/** How far each of [points] (oldest first) is below the highest balance up to it, in percent: 0 at a peak, else negative. */
fun underwater(points: List<WalletChartPoint>): List<WalletChartPoint> {
    var peak = Double.NEGATIVE_INFINITY
    return points.map { p ->
        peak = maxOf(peak, p.totalQuote)
        WalletChartPoint(p.timestampMs, if (peak > 0.0) (p.totalQuote - peak) / peak * 100.0 else 0.0)
    }
}

/**
 * How far below its peak each bot's balance was, from [windowStartMs] to [windowEndMs], under the
 * [WalletHistoryChart] of the same window. A peak counts from the whole history, so a window can
 * start below 0. One bot is filled in red; several are a line each, in their own colour.
 * [minLeft] as the chart above has it, so their times line up.
 */
@Composable
fun UnderwaterChart(
    series: List<WalletSeries>,
    windowStartMs: Long,
    windowEndMs: Long,
    modifier: Modifier = Modifier,
    minLeft: Dp = 0.dp
) {
    val measurer = rememberTextMeasurer()
    val zone = rememberDisplayTimeZone()
    val style = TextStyle(fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val lines = remember(series, windowStartMs, windowEndMs) {
        series.map { s -> s.color to underwater(s.points).filter { it.timestampMs in windowStartMs..windowEndMs } }
            .filter { it.second.isNotEmpty() }
    }
    Canvas(modifier) {
        if (lines.isEmpty()) return@Canvas
        val lowest = lines.minOf { (_, points) -> points.minOf { it.totalQuote } }.coerceAtMost(-0.1)
        val values = listOf(0.0, lowest / 2, lowest)
        val labels = formatYLabels(values).map { measurer.measure("$it%", style) }
        val margins = ChartMargins(labels, labelGap = 4.dp.toPx())
        val left = maxOf(margins.left, minLeft.toPx())
        val right = size.width - margins.right
        val top = margins.top
        val bottom = size.height - margins.bottom
        if (right <= left || bottom <= top) return@Canvas
        val span = (windowEndMs - windowStartMs).coerceAtLeast(1L)
        fun x(ms: Long) = left + ((ms - windowStartMs).toDouble() / span * (right - left)).toFloat()
        fun y(pct: Double) = top + (pct / lowest * (bottom - top)).toFloat()

        values.forEachIndexed { i, value ->
            drawLine(grid, Offset(left, y(value)), Offset(right, y(value)), (if (i == 0) 1.dp else 0.5.dp).toPx())
            drawText(labels[i], topLeft = Offset(left - labels[i].size.width - 4.dp.toPx(), y(value) - labels[i].size.height / 2f))
        }
        lines.forEach { (color, points) ->
            val line = Path().apply {
                moveTo(x(points[0].timestampMs), y(points[0].totalQuote))
                points.forEach { lineTo(x(it.timestampMs), y(it.totalQuote)) }
            }
            if (lines.size == 1) {
                val area = Path().apply {
                    moveTo(x(points.first().timestampMs), top)
                    points.forEach { lineTo(x(it.timestampMs), y(it.totalQuote)) }
                    lineTo(x(points.last().timestampMs), top)
                    close()
                }
                drawPath(area, ColorLoss.copy(alpha = 0.3f))
                drawPath(line, ColorLoss, style = Stroke(1.5.dp.toPx()))
            } else {
                drawPath(line, color, style = Stroke(1.5.dp.toPx()))
            }
        }
        drawTimeAxis(measurer, style, grid, left, right, bottom, ::x) { maxTicks, fits ->
            timeAxisTicks(windowStartMs, windowEndMs, zone, maxTicks, fits = fits)
        }
    }
}
