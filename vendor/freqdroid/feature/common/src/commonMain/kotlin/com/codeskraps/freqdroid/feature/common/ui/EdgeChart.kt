package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

/**
 * A rolling figure under [CumulativeProfitChart], at the same x for each point (give both the same
 * [minLeft], and [span] the chart's [cumulativeSpan]): a line green above [breakEven] and red below it, with [breakEven] dashed
 * and named [breakEvenLabel]. A null value is a gap. [format] writes the y labels.
 */
@Composable
fun EdgeChart(
    values: List<Double?>,
    /** When each of [values] is: the x axis is time, as the cumulative chart's. */
    timestamps: List<Long>,
    /** The moments the x axis spans: the cumulative chart's above it, which may run on to now. */
    span: LongRange?,
    breakEven: Double,
    breakEvenLabel: String,
    format: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    minLeft: Dp = 0.dp
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val refColor = MaterialTheme.colorScheme.onSurfaceVariant
    val zone = rememberDisplayTimeZone()

    Canvas(modifier.semantics { contentDescription = description }) {
        val present = values.filterNotNull()
        if (values.isEmpty()) return@Canvas
        val rawMin = minOf(present.minOrNull() ?: breakEven, breakEven)
        val rawMax = maxOf(present.maxOrNull() ?: breakEven, breakEven)
        val pad = (rawMax - rawMin).let { if (it > 0.0) it * 0.12 else 1.0 }
        val yMin = rawMin - pad
        val yMax = rawMax + pad
        val ySpan = yMax - yMin

        val gridCount = 3
        val yLabels = List(gridCount + 1) { i -> textMeasurer.measure(format(yMin + ySpan * i / gridCount), labelStyle) }
        val margins = ChartMargins(yLabels, labelGap = 4.dp.toPx())
        val left = maxOf(margins.left, minLeft.toPx())
        val right = size.width
        val top = margins.top
        val bottom = size.height - margins.bottom
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return@Canvas
        fun Double.toY(): Float = (bottom - (this - yMin) / ySpan * h).toFloat()

        for (i in 0..gridCount) {
            val y = bottom - i.toFloat() / gridCount * h
            drawLine(gridColor, Offset(left, y), Offset(right, y), strokeWidth = 0.5.dp.toPx())
            val label = yLabels[i]
            drawText(label, topLeft = Offset(left - label.size.width - 4.dp.toPx(), y - label.size.height / 2f))
        }
        drawLine(gridColor, Offset(left, top), Offset(left, bottom), strokeWidth = 1.dp.toPx())

        // Break-even: dashed, named at its left end, away from the newest points; under the line
        // when there's room, since the line usually runs above it.
        val evenY = breakEven.toY()
        drawLine(
            refColor, Offset(left, evenY), Offset(right, evenY), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        )
        val name = textMeasurer.measure(breakEvenLabel, labelStyle)
        val gap = 2.dp.toPx()
        val nameY = if (evenY + gap + name.size.height <= bottom) evenY + gap else evenY - gap - name.size.height
        drawText(name, topLeft = Offset(left + 4.dp.toPx(), nameY))

        // Each point at the cumulative chart's x for it: when it is.
        val axis = span ?: (timestamps.firstOrNull() ?: 0L)..(timestamps.lastOrNull() ?: 0L)
        val scale = TimeScale(axis, left, w)
        fun xAt(i: Int) = scale.x(timestamps.getOrElse(i) { axis.last })
        drawTimeAxis(
            textMeasurer = textMeasurer,
            style = labelStyle,
            markColor = gridColor,
            left = left,
            right = right,
            bottom = bottom,
            xOf = scale::x
        ) { maxTicks, fits -> timeAxisTicks(axis.first, axis.last, zone, maxTicks, fits = fits) }
        val stroke = 2.dp.toPx()
        for (i in 1 until values.size) {
            val a = values[i - 1] ?: continue
            val b = values[i] ?: continue
            drawLine(
                color = if (b >= breakEven) ColorProfit else ColorLoss,
                start = Offset(xAt(i - 1), a.toY()),
                end = Offset(xAt(i), b.toY()),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}
