package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import kotlin.math.abs

/**
 * One point on a cumulative-profit line: when a trade closed and the running total after it, and
 * when that trade opened ([openedMs], null when unknown or for a starting 0): the line stays flat
 * until then and rises during the trade ([cumulativePointsOf] builds them).
 */
data class CumulativePoint(
    val timestampMs: Long,
    val cumProfit: Double,
    val openedMs: Long? = null
)

/**
 * Cumulative profit of closed trades over time, one dot per trade at its close, its y axis fitted
 * to them (the zero line shows when it's in range). The x axis is time ([cumulativeSpan]): between
 * trades the line stays flat at the total, then rises or falls from when the next trade opened to
 * its close, so a pair that trades now and then shows its quiet stretches; trades that overlap join
 * dot to dot. Each part is green or red by the total it's at. [openProjection] (the last total plus
 * the open trades' profit) is a dashed step from the last dot to now. Used by Stats' Cumulative
 * chip, the Bot screen and a Performance row's screen.
 *
 * @param points what to plot, oldest first (a range selector's window is sliced by the caller)
 */
@Composable
fun CumulativeProfitChart(
    points: List<CumulativePoint>,
    openProjection: Double?,
    modifier: Modifier = Modifier,
    /** The least room for the y labels, to line up with a chart under this one ([EdgeChart]). */
    minLeft: Dp = 0.dp,
    /**
     * The moments the x axis spans, when a chart under this one shares it ([EdgeChart]); null:
     * [cumulativeSpan] of [points], to now with [openProjection].
     */
    span: LongRange? = null
) {
    val textMeasurer = rememberTextMeasurer()
    val zone = rememberDisplayTimeZone()
    val labelStyle = TextStyle(fontSize = 9.sp)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    // Where "now" is for the projection, fixed for this composition so redraws don't drift.
    val nowMs = remember(points, openProjection) { currentTimeMillis() }

    Canvas(modifier = modifier) {
        val visPoints = points
        if (visPoints.isEmpty()) return@Canvas

        val lastClosed = visPoints.last().cumProfit
        val projection = openProjection

        // Y range: what's on the chart (the points and the projection), so a window late in a
        // long history isn't squashed against a zero far below. The zero line shows when it's in range.
        val allValues = visPoints.map { it.cumProfit } + listOfNotNull(projection)
        val rawMin = allValues.min()
        val rawMax = allValues.max()
        val pad = (rawMax - rawMin).let { if (it > 0.0) it * 0.1 else maxOf(abs(rawMax) * 0.05, 1.0) }
        val yMin = rawMin - pad
        val yMax = rawMax + pad
        val ySpan = yMax - yMin

        val gridCount = 5
        val yLabels = List(gridCount + 1) { i ->
            textMeasurer.measure(
                maskAmount(formatYLabel(yMin + ySpan * i / gridCount)),
                labelStyle.copy(color = onSurfaceVariant)
            )
        }
        val margins = ChartMargins(yLabels, labelGap = 4.dp.toPx())

        val chartLeft = maxOf(margins.left, minLeft.toPx())
        val chartRight = size.width - margins.right
        val chartTop = margins.top
        val chartBottom = size.height - margins.bottom
        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        if (chartW <= 0f || chartH <= 0f) return@Canvas

        fun Double.toY(): Float = (chartBottom - ((this - yMin) / ySpan * chartH)).toFloat()

        // Grid + Y labels
        for (i in 0..gridCount) {
            val fraction = i.toFloat() / gridCount
            val y = chartBottom - fraction * chartH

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

        // Zero line, when it's in range
        if (0.0 in yMin..yMax) {
            drawLine(
                color = onSurfaceVariant.copy(alpha = 0.6f),
                start = Offset(chartLeft, 0.0.toY()),
                end = Offset(chartRight, 0.0.toY()),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Left axis border
        drawLine(
            color = gridColor,
            start = Offset(chartLeft, chartTop),
            end = Offset(chartLeft, chartBottom),
            strokeWidth = 1.dp.toPx()
        )

        // X axis: time, to now when the projection shows.
        val span = span ?: cumulativeSpan(visPoints, withProjection = projection != null, nowMs = nowMs) ?: return@Canvas
        val scale = TimeScale(span, chartLeft, chartW)
        drawTimeAxis(
            textMeasurer = textMeasurer,
            style = labelStyle.copy(color = onSurfaceVariant),
            markColor = gridColor,
            left = chartLeft,
            right = chartRight,
            bottom = chartBottom,
            xOf = scale::x
        ) { maxTicks, fits -> timeAxisTicks(span.first, span.last, zone, maxTicks, fits = fits) }

        // ── Closed-trade cumulative line ─────────────────────────────────────
        val strokePx = 2.dp.toPx()
        val dotR = 3.dp.toPx()
        val dotInner = 1.5.dp.toPx()

        // Build x,y positions for visible points
        val pts = visPoints.map { pt -> Triple(scale.x(pt.timestampMs), pt.cumProfit.toY(), pt.cumProfit) }

        // Flat at the last total until the trade opened (not before the last close: trades overlap),
        // then to its close. Each part coloured by the total it's at, the rise by where it ends.
        for (i in 1 until pts.size) {
            val (x0, y0, p0) = pts[i - 1]
            val (x1, y1, p1) = pts[i]
            val opened = visPoints[i].openedMs
            val xRise = if (opened == null) x0 else scale.x(opened).coerceIn(x0, x1)
            if (xRise > x0) {
                drawLine(
                    color = if (p0 >= 0) ColorProfit else ColorLoss,
                    start = Offset(x0, y0),
                    end = Offset(xRise, y0),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
            drawLine(
                color = if (p1 >= 0) ColorProfit else ColorLoss,
                start = Offset(xRise, y0),
                end = Offset(x1, y1),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }

        // Dots
        for ((x, y, profit) in pts) {
            val dotColor = if (profit >= 0) ColorProfit else ColorLoss
            drawCircle(dotColor, dotR, Offset(x, y))
            drawCircle(Color.White, dotInner, Offset(x, y))
        }

        // ── Open-trade projection line ────────────────────────────────────────
        if (projection != null && pts.isNotEmpty()) {
            val lastX = pts.last().first
            val lastY = pts.last().second
            // Projection endpoint: now, the span's end
            val projX = scale.x(span.last)
            val projY = projection.toY()

            val projColor = if (projection >= lastClosed) ColorProfit else ColorLoss

            // Dashed-style: draw as a series of short segments
            drawDashedLine(
                color = projColor,
                start = Offset(lastX, lastY),
                end = Offset(projX, projY),
                strokePx = strokePx,
                dashPx = 8.dp.toPx(),
                gapPx = 4.dp.toPx()
            )

            // Endpoint dot
            drawCircle(projColor, dotR, Offset(projX, projY))
            drawCircle(Color.White, dotInner, Offset(projX, projY))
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
    val len = kotlin.math.sqrt(dx * dx + dy * dy)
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

// ─────────────────────────────────────────────────────────────────────────────
// Helpers
// ─────────────────────────────────────────────────────────────────────────────

private fun formatYLabel(value: Double): String {
    val a = abs(value)
    return when {
        a >= 10_000 -> "${(value / 1000).toInt()}k"
        a >= 1_000 -> "${(value / 1000.0).roundTo1()}k"
        a >= 10 -> value.toInt().toString()
        else -> value.roundTo2().toString()
    }
}

