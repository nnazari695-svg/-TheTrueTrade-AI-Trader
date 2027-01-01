package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.common.util.ProfitBucket
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

fun DrawScope.drawProfitBucketChart(
    buckets: List<ProfitBucket>,
    mode: BucketMode,
    yAxisSuffix: String,
    textMeasurer: TextMeasurer,
    onSurfaceVariant: Color,
    gridColor: Color,
    barColor: Color,
    barBorderColor: Color
) {
    val canvasW = size.width
    val canvasH = size.height

    val n = buckets.size
    if (n == 0) return

    val labelStyle = TextStyle(fontSize = 9.sp, color = onSurfaceVariant)

    val profits = buckets.map { if (mode == BucketMode.ABSOLUTE) it.profitAbs else it.profitPct ?: 0.0 }
    val rawMin = profits.minOrNull() ?: 0.0
    val rawMax = profits.maxOrNull() ?: 0.0
    val profitMin = if (rawMin < 0) rawMin * 1.1 else 0.0
    val profitMax = if (rawMax > 0) rawMax * 1.1 else rawMax * 0.9
    val profitSpan = if (profitMax - profitMin == 0.0) 1.0 else profitMax - profitMin

    val maxCount = buckets.maxOf { it.tradeCount }.coerceAtLeast(1)

    // The axis labels first: each side is as wide as its widest label, so the chart takes
    // the rest of the width and the labels reach the page's edges.
    val gridCount = 5
    val leftLabels = List(gridCount + 1) { i ->
        val profitVal = profitMin + (profitMax - profitMin) * i / gridCount
        val text = formatYLabel(profitVal).let { if (yAxisSuffix == "%") it else maskAmount(it) } + yAxisSuffix
        textMeasurer.measure(text, labelStyle)
    }
    val rightLabels = List(gridCount + 1) { i -> textMeasurer.measure((maxCount * i / gridCount).toString(), labelStyle) }
    val labelGap = 4.dp.toPx()

    val leftMargin = leftLabels.maxOf { it.size.width } + labelGap
    val rightMargin = rightLabels.maxOf { it.size.width } + labelGap
    val bottomMargin = 36.dp.toPx()
    val topMargin = 12.dp.toPx()

    val chartLeft = leftMargin
    val chartRight = canvasW - rightMargin
    val chartTop = topMargin
    val chartBottom = canvasH - bottomMargin
    val chartW = chartRight - chartLeft
    val chartH = chartBottom - chartTop

    if (chartW <= 0f || chartH <= 0f) return

    // Grid + axis labels
    for (i in 0..gridCount) {
        val fraction = i.toFloat() / gridCount
        val y = chartBottom - fraction * chartH

        drawLine(color = gridColor, start = Offset(chartLeft, y), end = Offset(chartRight, y), strokeWidth = 0.5.dp.toPx())

        val leftM = leftLabels[i]
        drawText(leftM, topLeft = Offset(chartLeft - leftM.size.width - labelGap, y - leftM.size.height / 2f))

        val rightM = rightLabels[i]
        drawText(rightM, topLeft = Offset(chartRight + labelGap, y - rightM.size.height / 2f))
    }

    // Border lines
    drawLine(color = gridColor, start = Offset(chartLeft, chartTop), end = Offset(chartLeft, chartBottom), strokeWidth = 1.dp.toPx())
    drawLine(color = gridColor, start = Offset(chartRight, chartTop), end = Offset(chartRight, chartBottom), strokeWidth = 1.dp.toPx())

    val barWidth = chartW / n
    val labelStep = when { n <= 10 -> 1; n <= 15 -> 2; else -> 3 }

    for (i in buckets.indices) {
        val bucket = buckets[i]
        val x = chartLeft + i * barWidth

        // Count bar
        val countFrac = bucket.tradeCount.toFloat() / maxCount
        val barH = chartH * countFrac
        val barY = chartBottom - barH
        drawRect(color = barColor, topLeft = Offset(x + barWidth * 0.1f, barY), size = Size(barWidth * 0.8f, barH))
        drawRect(color = barBorderColor, topLeft = Offset(x + barWidth * 0.1f, barY), size = Size(barWidth * 0.8f, barH), style = Stroke(0.5.dp.toPx()))

        // X label
        if (i % labelStep == 0) {
            val m = textMeasurer.measure(bucket.label, labelStyle)
            val lx = (x + barWidth / 2f - m.size.width / 2f).coerceIn(0f, canvasW - m.size.width)
            drawText(m, topLeft = Offset(lx, chartBottom + 4.dp.toPx()))
        }
    }

    // Zero line — drawn only when 0 falls inside the visible profit range
    if (profitMin < 0.0 && profitMax > 0.0) {
        val zeroFrac = ((0.0 - profitMin) / profitSpan).toFloat().coerceIn(0f, 1f)
        val zeroY = chartBottom - zeroFrac * chartH
        drawLine(
            color = onSurfaceVariant,
            start = Offset(chartLeft, zeroY),
            end = Offset(chartRight, zeroY),
            strokeWidth = 0.75.dp.toPx()
        )
    }

    // Profit line
    data class Dot(val x: Float, val y: Float, val profit: Double)

    val dots = buckets.mapIndexed { i, bucket ->
        val profit = if (mode == BucketMode.ABSOLUTE) bucket.profitAbs else bucket.profitPct ?: 0.0
        val x = chartLeft + i * barWidth + barWidth / 2f
        val frac = ((profit - profitMin) / profitSpan).toFloat().coerceIn(0f, 1f)
        val y = chartBottom - frac * chartH
        Dot(x, y, profit)
    }

    val strokePx = 2.dp.toPx()
    for (i in 1 until dots.size) {
        val from = dots[i - 1]; val to = dots[i]
        drawLine(
            color = if (to.profit >= 0) ColorProfit else ColorLoss,
            start = Offset(from.x, from.y),
            end = Offset(to.x, to.y),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
    }

    val dotR = 3.dp.toPx(); val dotInner = 1.5.dp.toPx()
    for (dot in dots) {
        val c = if (dot.profit >= 0) ColorProfit else ColorLoss
        drawCircle(color = c, radius = dotR, center = Offset(dot.x, dot.y))
        drawCircle(color = Color.White, radius = dotInner, center = Offset(dot.x, dot.y))
    }
}

@Composable
fun ProfitBucketRow(
    label: String,
    profitAbs: String,
    profitPct: String,
    trades: String,
    isHeader: Boolean,
    profitColor: Color
) {
    val style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    val labelColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val valueColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else profitColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = style,
            fontWeight = weight,
            color = labelColor,
            modifier = Modifier.weight(1.8f)
        )
        Text(
            text = profitAbs,
            style = style,
            fontWeight = weight,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = trades,
            style = style,
            fontWeight = weight,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.6f)
        )
        Text(
            text = profitPct,
            style = style,
            fontWeight = weight,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun formatYLabel(value: Double): String {
    val a = abs(value)
    return when {
        a >= 10_000 -> "${(value / 1000).toInt()}k"
        a >= 1000 -> "${(value / 1000).roundTo1()}k"
        a >= 10 -> value.toInt().toString()
        else -> value.roundTo2().toString()
    }
}
