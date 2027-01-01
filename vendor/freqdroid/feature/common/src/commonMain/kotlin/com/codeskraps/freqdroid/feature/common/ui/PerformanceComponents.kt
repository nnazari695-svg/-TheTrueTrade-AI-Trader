package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import kotlin.math.abs

/**
 * More columns for a table's rows, beside what every row has: the label then stays while the rest
 * scrolls sideways, all rows together ([scroll]).
 *
 * @property of a row's by its label, in the order of [headers].
 */
class StatsFigures(val headers: List<String>, val scroll: ScrollState, val of: (String) -> List<String>)

/** The width at which a table with [count] more columns shows them all. */
fun figuresTableWidth(count: Int): Dp = FigureLabelWidth + FigureWidth * (3 + count) + 32.dp

/**
 * The Performance table as items of the caller's list: the column header sticks to the top while
 * [rows] scroll under it (anything the caller adds before it scrolls away). Tapping a row calls
 * [onRowClick] with its label. A bar under each row is its profit from a zero line they share
 * ([StatsScale]), and a total in [currency] ends the table. "No data" without rows.
 */
@OptIn(ExperimentalFoundationApi::class)
fun LazyListScope.statsTableItems(
    rows: List<StatsRow>,
    labelHeader: String,
    /** The labels are pairs (the Performance tab): drawn as [PairText] draws one. */
    labelsArePairs: Boolean = false,
    currency: String = "",
    figures: StatsFigures? = null,
    onRowClick: ((String) -> Unit)? = null
) {
    if (rows.isEmpty()) {
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("No data", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    stickyHeader {
        Column(Modifier.background(MaterialTheme.colorScheme.background)) {
            StatsRowItem(
                label = labelHeader,
                profitPct = "Profit %",
                profitAbs = "Profit",
                count = "Count",
                isHeader = true,
                figures = figures?.headers,
                scroll = figures?.scroll
            )
            HorizontalDivider()
        }
    }
    val scale = StatsScale(rows)
    items(rows, key = { it.label }) { row ->
        StatsRowItem(
            label = row.label,
            labelIsPair = labelsArePairs,
            profitPct = fmt2(row.profitPct),
            profitAbs = fmtAmount2(row.profitAbs),
            count = row.count.toString(),
            profitColor = signColor(row.profitAbs),
            pctColor = signColor(row.profitPct),
            bar = scale.barOf(row),
            figures = figures?.of(row.label),
            scroll = figures?.scroll,
            onClick = onRowClick?.let { { it(row.label) } }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    item {
        val total = rows.sumOf { it.profitAbs }
        StatsRowItem(
            label = if (currency.isBlank()) "Total" else "Total ($currency)",
            // Each row's is FreqTrade's own, of its trades: they don't add up.
            profitPct = "",
            profitAbs = fmtAmount2(total),
            count = rows.sumOf { it.count }.toString(),
            profitColor = signColor(total),
            fontWeight = FontWeight.Medium,
            // They don't add up either.
            figures = figures?.headers?.map { "" },
            scroll = figures?.scroll
        )
    }
}

fun signColor(value: Double): Color = if (value >= 0) ColorProfit else ColorLoss

/** The profits [rows]' bars go between, zero always among them, so the bars can be compared. */
class StatsScale(rows: List<StatsRow>) {
    private val low = minOf(0.0, rows.minOfOrNull { it.profitAbs } ?: 0.0)
    private val high = maxOf(0.0, rows.maxOfOrNull { it.profitAbs } ?: 0.0)
    private val span = (high - low).takeIf { it > 0.0 } ?: 1.0

    fun barOf(row: StatsRow): StatsBar =
        StatsBar(zero = ((0.0 - low) / span).toFloat(), end = ((row.profitAbs - low) / span).toFloat())
}

/** A bar from [zero] to [end], both 0 (left) to 1 of the row's width: to the right is profit, to the left loss. */
data class StatsBar(val zero: Float, val end: Float)

@Composable
private fun StatsBarLine(bar: StatsBar) {
    val zeroColor = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp)) {
        val zero = bar.zero * size.width
        // A tiny profit or loss still shows; none has no bar.
        if (bar.end != bar.zero) {
            val width = (abs(bar.end - bar.zero) * size.width).coerceAtLeast(2.dp.toPx())
            val profit = bar.end > bar.zero
            drawRect(
                (if (profit) ColorProfit else ColorLoss).copy(alpha = 0.85f),
                Offset(if (profit) zero else zero - width, 0f),
                Size(width, size.height)
            )
        }
        drawLine(zeroColor, Offset(zero, 0f), Offset(zero, size.height), 1.dp.toPx())
    }
}

@Composable
fun StatsRowItem(
    label: String,
    labelIsPair: Boolean = false,
    profitPct: String,
    profitAbs: String,
    count: String,
    isHeader: Boolean = false,
    profitColor: Color = MaterialTheme.colorScheme.onSurface,
    pctColor: Color = profitColor,
    fontWeight: FontWeight = FontWeight.Normal,
    /** The row's profit under it, on the table's scale ([StatsScale]). */
    bar: StatsBar? = null,
    /** More values after the count, all of a table's rows scrolling sideways with [scroll]; null for none. */
    figures: List<String>? = null,
    scroll: ScrollState? = null,
    onClick: (() -> Unit)? = null
) {
    val textStyle = if (isHeader) MaterialTheme.typography.labelSmall
                    else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else fontWeight
    val labelColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant
                     else MaterialTheme.colorScheme.onSurface
    val valueColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else profitColor

    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        val plainColor = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface

        @Composable
        fun Value(text: String, color: Color, modifier: Modifier) = Text(
            text = text, style = textStyle, fontWeight = weight, color = color, textAlign = TextAlign.End, modifier = modifier
        )
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (labelIsPair) pairAnnotated(label, pairQuoteColor()) else AnnotatedString(label),
                style = textStyle,
                fontWeight = weight,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (figures == null) Modifier.weight(1.8f) else Modifier.width(FigureLabelWidth)
            )
            if (figures == null || scroll == null) {
                Value(profitPct, if (isHeader) valueColor else pctColor, Modifier.weight(0.9f))
                Value(profitAbs, valueColor, Modifier.weight(1.1f))
                Value(count, plainColor, Modifier.weight(0.5f))
            } else Row(
                Modifier.weight(1f).keepsSideways(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                Value(profitPct, if (isHeader) valueColor else pctColor, Modifier.width(FigureWidth))
                Value(profitAbs, valueColor, Modifier.width(FigureWidth))
                Value(count, plainColor, Modifier.width(FigureWidth))
                figures.forEach { Value(it, plainColor, Modifier.width(FigureWidth)) }
            }
        }
        bar?.let { StatsBarLine(it) }
    }
}

/**
 * What [scroll] has left at its end goes no further: the table is in pages that change with a
 * sideways swipe, and scrolling to its last column would go on to the next page. The label's
 * column still swipes, and all of it when every column fits.
 */
private fun Modifier.keepsSideways(scroll: ScrollState): Modifier = this
    .pointerInput(scroll) {
        // A wheel or trackpad that a scroll at its end lets through; the row had it first.
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll || scroll.maxValue == 0) continue
                event.changes.forEach { if (abs(it.scrollDelta.x) > abs(it.scrollDelta.y)) it.consume() }
            }
        }
    }
    .nestedScroll(object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            if (scroll.maxValue == 0) Offset.Zero else Offset(available.x, 0f)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
            if (scroll.maxValue == 0) Velocity.Zero else Velocity(available.x, 0f)
    })

private val FigureLabelWidth = 104.dp
private val FigureWidth = 74.dp
