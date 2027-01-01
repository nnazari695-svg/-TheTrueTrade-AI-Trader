package com.codeskraps.freqdroid.feature.dashboard.profitdistribution

import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import kotlin.math.round
import kotlin.math.max
import kotlin.math.ceil
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

@Composable
internal fun ProfitDistributionPage(viewModel: ProfitDistributionViewModel) {
    val state by viewModel.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current)
    ) {
        // Bar count, then absolute or relative: chips sharing the width, 16 dp in, as on the other pages.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BIN_SIZES.forEach { size ->
                SelectorChip(
                    text = size.toString(),
                    selected = state.binSize == size,
                    onClick = { viewModel.setBinSize(size) },
                    modifier = Modifier.weight(1f),
                    fillWidth = true
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BucketMode.entries.forEach { mode ->
                SelectorChip(
                    text = when (mode) {
                        BucketMode.ABSOLUTE -> "Absolute"
                        BucketMode.RELATIVE -> "Relative %"
                    },
                    selected = state.mode == mode,
                    onClick = { viewModel.setMode(mode) },
                    modifier = Modifier.weight(1f),
                    fillWidth = true
                )
            }
        }

        when {
            state.isLoading -> {
                FreqDroidSpinner(Modifier.fillMaxSize())
            }
            state.bins.isEmpty() || state.bins.all { it.count == 0 } -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No closed trades",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                DistributionChart(
                    bins = state.bins,
                    averageWin = state.averageWin,
                    averageLoss = state.averageLoss,
                    mode = state.mode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 8.dp)
                )
                AverageLegend(state.averageWin, state.averageLoss, state.mode)
            }
        }
    }
}

/** Break-even (solid), average loss and average win (dashed) lines, as FreqUI draws them. */
private val DASH = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

@Composable
internal fun DistributionChart(
    bins: List<DistributionBin>,
    averageWin: Double?,
    averageLoss: Double?,
    mode: BucketMode = BucketMode.RELATIVE,
    modifier: Modifier = Modifier
) {
    val suffix = mode.suffix
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 9.sp)
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier) {
        val canvasW = size.width
        val canvasH = size.height

        if (bins.isEmpty()) return@Canvas

        val maxCount = bins.maxOf { it.count }.coerceAtLeast(1)

        // Nice Y-axis ticks
        val yTicks = niceAxisTicks(0, maxCount, tickCount = 5)
        val yMax = yTicks.last().toDouble()
        val yLabels = yTicks.associateWith {
            textMeasurer.measure(it.toString(), labelStyle.copy(color = onSurfaceVariant))
        }

        // Margins: the left one as wide as the widest count, so the chart reaches the page's
        // edges; the X labels are kept inside the plot's width.
        val labelGap = 4.dp.toPx()
        val leftMargin = (yLabels.values.maxOf { it.size.width }) + labelGap
        val rightMargin = 0f
        val bottomMargin = 24.dp.toPx() // X-axis (profit)
        val topMargin = 12.dp.toPx()

        val chartLeft = leftMargin
        val chartRight = canvasW - rightMargin
        val chartTop = topMargin
        val chartBottom = canvasH - bottomMargin
        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        if (chartW <= 0f || chartH <= 0f) return@Canvas

        // Grid lines + Y labels
        for (tick in yTicks) {
            val fraction = tick.toFloat() / yMax.toFloat()
            val y = chartBottom - fraction * chartH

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
                    chartLeft - measured.size.width - labelGap,
                    y - measured.size.height / 2f
                )
            )
        }

        // Left axis border
        drawLine(
            color = gridColor,
            start = Offset(chartLeft, chartTop),
            end = Offset(chartLeft, chartBottom),
            strokeWidth = 1.dp.toPx()
        )
        // Bottom axis border
        drawLine(
            color = gridColor,
            start = Offset(chartLeft, chartBottom),
            end = Offset(chartRight, chartBottom),
            strokeWidth = 1.dp.toPx()
        )

        // A profit axis from the first bar's start to the last one's end.
        val xMin = bins.first().start
        val xMax = bins.last().end
        fun xOf(pct: Double): Float = chartLeft + ((pct - xMin) / (xMax - xMin)).toFloat() * chartW

        // Bars: three quarters of their bin's width, centred on it, as FreqUI's.
        for (bin in bins) {
            if (bin.count == 0) continue
            val slotLeft = xOf(bin.start)
            val slotW = xOf(bin.end) - slotLeft
            val barW = slotW * 0.75f
            val barLeft = slotLeft + (slotW - barW) / 2f
            val barH = chartH * (bin.count / yMax).toFloat()
            val barTop = chartBottom - barH
            val barColor = if (bin.isProfit) ColorProfit else ColorLoss
            // A bar that also holds the clipped outliers is faded.
            drawRect(
                color = barColor.copy(alpha = if (bin.clipped) 0.35f else 0.8f),
                topLeft = Offset(barLeft, barTop),
                size = Size(barW, barH)
            )

            val countMeasured = textMeasurer.measure(
                bin.count.toString(),
                labelStyle.copy(color = onSurfaceVariant)
            )
            // Only where it fits over its own bin: at 50 bins neighbours would run together.
            if (countMeasured.size.width + 2.dp.toPx() <= slotW) {
                val cx = slotLeft + slotW / 2f - countMeasured.size.width / 2f
                val cy = (barTop - countMeasured.size.height - 2.dp.toPx()).coerceAtLeast(chartTop)
                drawText(countMeasured, topLeft = Offset(cx, cy))
            }
        }

        // X labels: round values, as many as fit.
        val sample = textMeasurer.measure("-00.0%", labelStyle)
        val maxLabels = (chartW / (sample.size.width + 12.dp.toPx())).toInt().coerceAtLeast(2)
        val xStep = niceStep((xMax - xMin) / maxLabels)
        var tick = ceil(xMin / xStep - 1e-9) * xStep
        while (tick <= xMax + 1e-9) {
            val x = xOf(tick)
            val measured = textMeasurer.measure(formatAxisValue(tick, xStep, suffix).let { if (suffix == "%") it else maskAmount(it) }, labelStyle.copy(color = onSurfaceVariant))
            val lx = (x - measured.size.width / 2f).coerceIn(chartLeft, chartRight - measured.size.width)
            drawLine(gridColor, Offset(x, chartBottom), Offset(x, chartBottom + 3.dp.toPx()), 1.dp.toPx())
            drawText(measured, topLeft = Offset(lx, chartBottom + 5.dp.toPx()))
            tick += xStep
        }

        // Break-even, average loss and average win, over the bars.
        if (xMin < 0.0 && xMax > 0.0) {
            drawLine(onSurfaceVariant, Offset(xOf(0.0), chartTop), Offset(xOf(0.0), chartBottom), 1.dp.toPx())
        }
        averageLoss?.let {
            drawLine(ColorLoss, Offset(xOf(it), chartTop), Offset(xOf(it), chartBottom), 1.5.dp.toPx(), pathEffect = DASH)
        }
        averageWin?.let {
            drawLine(ColorProfit, Offset(xOf(it), chartTop), Offset(xOf(it), chartBottom), 1.5.dp.toPx(), pathEffect = DASH)
        }
    }
}

/** The averages the dashed lines mark, with their values, since a phone has no hover. */
@Composable
internal fun AverageLegend(averageWin: Double?, averageLoss: Double?, mode: BucketMode = BucketMode.RELATIVE) {
    val suffix = mode.suffix
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        averageLoss?.let { LegendItem(ColorLoss, "Avg. loss ${averageText(it, suffix)}") }
        averageWin?.let { LegendItem(ColorProfit, "Avg. win ${averageText(it, suffix)}") }
    }
}

/** A percentage with its [suffix], or an amount (hidden in privacy mode) without one. */
private fun averageText(value: Double, suffix: String): String =
    if (suffix == "%") "${fmt2(value)}$suffix" else fmtAmount2(value)

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 16.dp, height = 2.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

/** "%" for profit in % of the stake; nothing for stake currency, as Profit over time's axis. */
private val BucketMode.suffix: String get() = if (this == BucketMode.RELATIVE) "%" else ""

/** An axis tick: as many decimals as the [step] needs ("-2%", "0.5%", "0.25%"). */
private fun formatAxisValue(v: Double, step: Double, suffix: String): String {
    val decimals = max(0, -floor(log10(step) + 1e-9).toInt()).let { if (step * 10.0.pow(it) % 1.0 > 1e-6) it + 1 else it }
    return "${roundTo(v, decimals)}$suffix"
}

private fun roundTo(v: Double, decimals: Int): String {
    val scale = 10.0.pow(decimals)
    val r = round(v * scale) / scale
    return if (decimals == 0 || r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

/** Produce 4–6 round tick values from 0 to a value above [max]. */
private fun niceAxisTicks(min: Int, max: Int, tickCount: Int): List<Int> {
    if (max <= 0) return listOf(0, 1)
    val rawStep = max.toDouble() / tickCount
    // Round step up to 1, 2, 5, 10, 20, 25, 50, 100 …
    val magnitude = 10.0.pow(floor(log10(rawStep)))
    val normalised = rawStep / magnitude
    val niceNorm = when {
        normalised <= 1.0 -> 1.0
        normalised <= 2.0 -> 2.0
        normalised <= 2.5 -> 2.5
        normalised <= 5.0 -> 5.0
        else -> 10.0
    }
    val step = (niceNorm * magnitude).toInt().coerceAtLeast(1)
    val ticks = mutableListOf<Int>()
    var v = 0
    while (v <= max + step) {
        ticks.add(v)
        v += step
    }
    return ticks
}

