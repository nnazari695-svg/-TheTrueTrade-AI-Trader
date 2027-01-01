package com.codeskraps.freqdroid.feature.dashboard.tradeslog

import com.codeskraps.freqdroid.feature.common.ui.columnRanges
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.getValue
import com.codeskraps.freqdroid.feature.common.ui.RangePreviewStyle
import com.codeskraps.freqdroid.feature.common.ui.RangeSelector
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

@Composable
internal fun TradesLogPage(viewModel: TradesLogViewModel) {
    val state by viewModel.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + LocalBottomBarPadding.current)
    ) {
        when {
            state.isLoading -> {
                FreqDroidSpinner(Modifier.fillMaxSize())
            }
            state.entries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No closed trades",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                val density = LocalDensity.current
                TradesLogChart(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        // The first window: as many trades as the plot (less its axis) fits.
                        .onSizeChanged { size ->
                            val plotDp = with(density) { size.width.toDp().value } - 36f
                            viewModel.setVisibleCount(initialTradeCount(plotDp))
                        }
                )

                val preview = remember(state.entries) { state.entries.map { it.profitPct } }
                RangeSelector(
                    totalCount = state.entries.size,
                    windowStart = state.windowStart,
                    windowEnd = state.windowEnd,
                    onWindowChange = { s, e -> viewModel.setWindow(s, e) },
                    preview = preview,
                    previewStyle = RangePreviewStyle.BARS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(48.dp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Chart
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun TradesLogChart(
    state: TradesLogState,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 9.sp)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val zeroLineColor = MaterialTheme.colorScheme.outline

    Canvas(modifier = modifier) {
        val canvasW = size.width
        val canvasH = size.height

        val visEntries = state.entries.subList(
            state.windowStart,
            (state.windowEnd + 1).coerceAtMost(state.entries.size)
        )
        if (visEntries.isEmpty()) return@Canvas

        val n = visEntries.size

        // Y range based on visible profit %
        val pcts = visEntries.map { it.profitPct }
        val rawMin = pcts.minOrNull() ?: 0.0
        val rawMax = pcts.maxOrNull() ?: 0.0
        // Ensure zero is always visible and add a 10% margin
        val yMin = minOf(rawMin, 0.0).let { v ->
            if (v < 0) v * 1.1 else v - 1.0
        }
        val yMax = maxOf(rawMax, 0.0).let { v ->
            if (v > 0) v * 1.1 else v + 1.0
        }
        val ySpan = (yMax - yMin).let { if (it == 0.0) 1.0 else it }

        // Nice Y ticks for right axis
        val yTicks = niceDoubleAxisTicks(yMin, yMax, tickCount = 5)
        val yLabels = yTicks.associateWith {
            textMeasurer.measure(formatPctLabel(it), labelStyle.copy(color = onSurfaceVariant))
        }

        // Margins: the right one hosts the Y axis (profit %), as wide as its widest label, so the
        // chart reaches the page's edges.
        val labelGap = 4.dp.toPx()
        val leftMargin = 0f
        val rightMargin = (yLabels.values.maxOfOrNull { it.size.width } ?: 0) + labelGap
        val bottomMargin = 4.dp.toPx()
        val topMargin = 12.dp.toPx()

        val chartLeft = leftMargin
        val chartRight = canvasW - rightMargin
        val chartTop = topMargin
        val chartBottom = canvasH - bottomMargin
        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        if (chartW <= 0f || chartH <= 0f) return@Canvas

        fun Double.toY(): Float = (chartBottom - ((this - yMin) / ySpan * chartH)).toFloat()

        // Grid lines + right Y labels
        for (tick in yTicks) {
            val y = tick.toY()
            if (y < chartTop - 2f || y > chartBottom + 2f) continue

            drawLine(
                color = gridColor,
                start = Offset(chartLeft, y),
                end = Offset(chartRight, y),
                strokeWidth = 0.5.dp.toPx()
            )

            val measured = yLabels.getValue(tick)
            drawText(
                measured,
                topLeft = Offset(
                    chartRight + labelGap,
                    y - measured.size.height / 2f
                )
            )
        }

        // Zero line (prominent)
        val zeroY = 0.0.toY()
        if (zeroY in chartTop..chartBottom) {
            drawLine(
                color = zeroLineColor,
                start = Offset(chartLeft, zeroY),
                end = Offset(chartRight, zeroY),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Right axis border
        drawLine(
            color = gridColor,
            start = Offset(chartRight, chartTop),
            end = Offset(chartRight, chartBottom),
            strokeWidth = 1.dp.toPx()
        )
        // Bottom axis border
        drawLine(
            color = gridColor,
            start = Offset(chartLeft, chartBottom),
            end = Offset(chartRight, chartBottom),
            strokeWidth = 1.dp.toPx()
        )

        // Bars
        val barSlotW = chartW / n
        val barPadding = (barSlotW * 0.1f).coerceAtMost(3.dp.toPx())

        // Bars. A window too wide for a bar per trade (under 3 dp each) is grouped into columns,
        // each showing its biggest win and biggest loss ([columnRanges]), so outliers stay visible.
        val minSlot = 3.dp.toPx()
        val grouped = barSlotW < minSlot
        val ranges = columnRanges(pcts, columns = if (grouped) (chartW / minSlot).toInt().coerceAtLeast(1) else n)
        for (r in ranges) {
            val slotLeft = chartLeft + r.first * barSlotW
            val slotW = (r.last - r.first + 1) * barSlotW
            val pad = if (grouped) 0.5.dp.toPx() else barPadding
            val left = slotLeft + pad
            val w = (slotW - pad * 2f).coerceAtLeast(1f)
            if (r.max >= 0.0) drawTradeBar(ColorProfit, left, r.max.toY(), w, zeroY, outline = !grouped)
            if (r.min < 0.0) drawTradeBar(ColorLoss, left, zeroY, w, r.min.toY(), outline = !grouped)
        }

    }
}

/** A bar from [y1] to [y2] (either order), filled, with a 1 dp outline when there's room for one. */
private fun DrawScope.drawTradeBar(color: Color, left: Float, y1: Float, w: Float, y2: Float, outline: Boolean) {
    val top = minOf(y1, y2)
    val h = abs(y2 - y1).coerceAtLeast(1f)
    drawRect(color.copy(alpha = 0.7f), Offset(left, top), Size(w, h))
    if (outline) drawRect(color, Offset(left, top), Size(w, h), style = Stroke(width = 1.dp.toPx()))
}

// ─────────────────────────────────────────────────────────────────────────────
// Helpers
// ─────────────────────────────────────────────────────────────────────────────

private fun formatPctLabel(value: Double): String {
    val abs = abs(value)
    val rounded = if (abs >= 10) value.toInt().toString()
    else {
        val r = floor(value * 10 + if (value >= 0) 0.5 else -0.5) / 10
        if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }
    return "$rounded%"
}

/** Produce ~5 nice double tick values spanning [minVal, maxVal]. */
private fun niceDoubleAxisTicks(minVal: Double, maxVal: Double, tickCount: Int): List<Double> {
    val span = maxVal - minVal
    if (span == 0.0) return listOf(minVal)
    val rawStep = span / tickCount
    val magnitude = 10.0.pow(floor(log10(abs(rawStep))))
    val normalised = rawStep / magnitude
    val niceNorm = when {
        normalised <= 1.0 -> 1.0
        normalised <= 2.0 -> 2.0
        normalised <= 2.5 -> 2.5
        normalised <= 5.0 -> 5.0
        else -> 10.0
    }
    val step = niceNorm * magnitude

    val ticks = mutableListOf<Double>()
    var v = floor(minVal / step) * step
    while (v <= maxVal + step * 0.01) {
        if (v >= minVal - step * 0.01) ticks.add(v)
        v += step
    }
    return ticks
}
