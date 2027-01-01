package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorPending
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit

val SliceColors = listOf(
    Color(0xFF4FC3F7), // light blue
    Color(0xFF81C784), // green
    Color(0xFFFFB74D), // orange
    Color(0xFFBA68C8), // purple
    Color(0xFFFF8A65), // deep orange
    Color(0xFF4DB6AC), // teal
    Color(0xFFE57373), // red
    Color(0xFFFFF176), // yellow
    Color(0xFF90A4AE), // blue-grey
    Color(0xFFF06292), // pink
)

/** The stake currency's slice, on every balance chart. */
val StakeSliceColor = Color(0xFF4FC3F7) // light blue, the first of SliceColors
// No orange: the open orders' slice is amber (ColorPending).
private val OtherSliceColors = SliceColors - StakeSliceColor - Color(0xFFFFB74D)

/**
 * One slice of a balance chart and its row: a currency, or the stake the open entry orders hold
 * ([currency] null). [amount] is its share in the stake currency.
 */
data class BalanceSlice(val currency: CurrencyBalance?, val amount: Double, val color: Color) {
    val isOpenOrders: Boolean get() = currency == null
}

/**
 * The balance charts' slices in order, each with its colour: the stake currency first (from 12
 * o'clock, top of the legend) in [StakeSliceColor], then the rest largest first, then the open
 * orders in [openOrdersColor]. FreqTrade's `/balance` order changes with the pairs and amounts,
 * so colouring by it moved and recoloured the stake currency.
 *
 * The stake [inOpenOrders] hold is part of the stake currency's balance, so its slice is taken
 * out of the stake currency's (never more than that) and the slices still add up to the total.
 */
fun balanceSlices(
    currencies: List<CurrencyBalance>,
    stakeCurrency: String,
    inOpenOrders: Double = 0.0,
    openOrdersColor: Color = Color(0xFFFFAB40),
): List<BalanceSlice> {
    val stake = stakeCurrency.trim()
    val (stakeRows, others) = currencies.partition { stake.isNotEmpty() && it.currency.trim().equals(stake, ignoreCase = true) }
    val held = stakeRows.sumOf { it.estStake }
    val inOrders = inOpenOrders.coerceIn(0.0, held.coerceAtLeast(0.0))
    var left = inOrders
    val stakeSlices = stakeRows.map { row ->
        val taken = minOf(left, row.estStake.coerceAtLeast(0.0))
        left -= taken
        BalanceSlice(row, row.estStake - taken, StakeSliceColor)
    }
    val otherSlices = others.sortedByDescending { it.estStake }
        .mapIndexed { i, c -> BalanceSlice(c, c.estStake, OtherSliceColors[i % OtherSliceColors.size]) }
    val openOrders = if (inOrders > 0.0) listOf(BalanceSlice(null, inOrders, openOrdersColor)) else emptyList()
    return stakeSlices + otherSlices + openOrders
}

@Composable
fun DonutChartSection(
    currencies: List<CurrencyBalance>,
    totalEstStake: Double,
    total: Double,
    stakeCurrency: String,
    startingCapitalRatio: Double,
    inOpenOrders: Double = 0.0
) {
    val slices = balanceSlices(currencies, stakeCurrency, inOpenOrders, ColorPending).map {
        Pair((it.amount / totalEstStake * 360f).toFloat(), it.color)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(240.dp)) {
            val strokeWidth = 52.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            var startAngle = -90f
            slices.forEach { (sweep, color) ->
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = sweep - 1f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )
                startAngle += sweep
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val pctColor = if (startingCapitalRatio >= 0) ColorProfit else ColorLoss
            Text(
                text = fmtAmount2(total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stakeCurrency,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${fmt2(startingCapitalRatio * 100)}%",
                style = MaterialTheme.typography.bodySmall,
                color = pctColor
            )
        }
    }
}

/**
 * The Bot screen's balance: a plain pie (no total in the middle, it's small there) with a legend
 * of the largest shares beside it. Slices are ordered and coloured as on Stats' donut
 * ([balanceSlices]): the stake currency first, always in the same colour, the open orders last.
 */
@Composable
fun BalancePieChart(
    currencies: List<CurrencyBalance>,
    stakeCurrency: String,
    modifier: Modifier = Modifier,
    inOpenOrders: Double = 0.0
) {
    val total = currencies.sumOf { it.estStake }.takeIf { it > 0.0 } ?: return
    val colored = balanceSlices(currencies, stakeCurrency, inOpenOrders, ColorPending)
    val (openOrders, legend) = colored.partition { it.isOpenOrders }
    val gap = MaterialTheme.colorScheme.background

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.fillMaxHeight().aspectRatio(1f)) {
            var start = -90f
            colored.forEach { slice ->
                val sweep = (slice.amount / total * 360.0).toFloat()
                drawArc(color = slice.color, startAngle = start, sweepAngle = sweep, useCenter = true)
                start += sweep
            }
            // Thin lines between slices, in the background colour.
            if (colored.size > 1) {
                start = -90f
                colored.forEach { slice ->
                    val sweep = (slice.amount / total * 360.0).toFloat()
                    drawArc(
                        color = gap,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = true,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    start += sweep
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        // The pie's height is fixed, so the legend shows only the rows that fit in it (more of
        // them with a large font): the open orders' row always, then "+N more" for the rest.
        val measurer = rememberTextMeasurer()
        val rowStyle = MaterialTheme.typography.bodySmall
        val moreStyle = MaterialTheme.typography.labelSmall
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            val density = LocalDensity.current
            val rowHeight = with(density) { measurer.measure("Ag%", rowStyle).size.height.toDp() }
            val moreHeight = with(density) { measurer.measure("+9 more", moreStyle).size.height.toDp() }
            val rows = pieLegendRows(
                available = maxHeight.value,
                rowHeight = rowHeight.value,
                moreHeight = moreHeight.value,
                spacing = PIE_LEGEND_SPACING.value,
                legend = legend.size,
                openOrders = openOrders.size,
            )
            val shown = legend.take(rows)
            Column(verticalArrangement = Arrangement.spacedBy(PIE_LEGEND_SPACING)) {
                shown.forEach { PieLegendRow(it.currency?.currency.orEmpty(), it.amount / total, it.color) }
                if (legend.size > shown.size) {
                    Text(
                        text = "+${legend.size - shown.size} more",
                        style = moreStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                openOrders.forEach { PieLegendRow("Open orders", it.amount / total, it.color) }
            }
        }
    }
}

@Composable
private fun PieLegendRow(label: String, share: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${fmt2(share * 100)}%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private const val PIE_LEGEND_ROWS = 7
private val PIE_LEGEND_SPACING = 6.dp

/**
 * How many of the [legend] currencies' rows the pie's legend shows (at most [PIE_LEGEND_ROWS]) in
 * [available] height, with the [openOrders] rows always shown and a "+N more" line when some
 * currencies are left out. Heights in dp.
 */
internal fun pieLegendRows(
    available: Float,
    rowHeight: Float,
    moreHeight: Float,
    spacing: Float,
    legend: Int,
    openOrders: Int,
): Int {
    fun height(rows: Int, more: Boolean): Float {
        val lines = rows + openOrders + if (more) 1 else 0
        if (lines == 0) return 0f
        return (rows + openOrders) * rowHeight + (if (more) moreHeight else 0f) + (lines - 1) * spacing
    }
    val all = minOf(legend, PIE_LEGEND_ROWS)
    if (all == legend && height(all, more = false) <= available) return all
    for (rows in all downTo 1) {
        if (height(rows, more = true) <= available) return rows
    }
    return 0
}

@Composable
fun CurrencyRowItem(
    currency: String,
    available: String,
    estStake: String,
    isHeader: Boolean,
    color: Color?
) {
    val textStyle = if (isHeader) MaterialTheme.typography.labelSmall
                    else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    val labelColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant
                     else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isHeader && color != null) {
            Canvas(modifier = Modifier.size(8.dp)) {
                drawCircle(color = color)
            }
            Spacer(Modifier.width(8.dp))
        } else {
            Spacer(Modifier.width(16.dp))
        }

        Text(
            text = currency,
            style = textStyle,
            fontWeight = weight,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.5f)
        )
        Text(
            text = available,
            style = textStyle,
            fontWeight = weight,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = estStake,
            style = textStyle,
            fontWeight = weight,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
