package com.codeskraps.freqdroid.feature.common.widget

import androidx.compose.ui.graphics.toArgb
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.common.util.todayUtcDateParts
import kotlinx.serialization.Serializable

/**
 * Everything the iPhone widgets show, ready to draw: the app writes it as JSON for the widget
 * extension, which doesn't link this framework. `iosApp/FreqDroidWidget/WidgetSnapshot.swift`
 * decodes it; keep the two the same.
 */
@Serializable
data class WidgetSnapshot(
    /** The UTC day (year, month, day) that [WidgetFigures.today] is about. */
    val year: Int,
    val month: Int,
    val day: Int,
    val palette: SnapshotPalette,
    /** All bots first, then each bot, in the app's order. */
    val cards: List<WidgetCard>,
)

/** Colours as 0xRRGGBB. */
@Serializable
data class SnapshotColor(val day: Int, val night: Int)

@Serializable
data class SnapshotPalette(
    val background: SnapshotColor,
    val text: SnapshotColor,
    val muted: SnapshotColor,
    val divider: SnapshotColor,
    val profit: SnapshotColor,
    val loss: SnapshotColor,
    val line: SnapshotColor,
)

@Serializable
data class WidgetCard(
    /** Null for all bots. */
    val botId: Long?,
    val title: String,
    /** Instead of [figures]. */
    val message: String? = null,
    val figures: WidgetFigures? = null,
)

/** [text] has the currency, [number] doesn't; [sign] is -1, 0 or 1. */
@Serializable
data class SnapshotAmount(val text: String, val number: String, val sign: Int)

@Serializable
data class WidgetFigures(
    val state: String,
    val isProblem: Boolean,
    val isStale: Boolean,
    val updatedAtMs: Long,
    val open: SnapshotAmount,
    val detail: String,
    val today: SnapshotAmount?,
    val balance: SnapshotAmount,
    /** What the chart shows, or that there's nothing to; empty for a bot turned off. */
    val chartLabel: String,
    val line: List<Double>?,
    val bars: List<Double>?,
    val rows: List<SnapshotRow>,
    val noRowsText: String,
)

@Serializable
data class SnapshotRow(
    val botId: Long,
    val title: String,
    val detail: String,
    val profit: SnapshotAmount,
    val ratio: String?,
    val isStale: Boolean,
)

fun widgetSnapshot(
    data: WidgetData,
    palette: WidgetPalette,
    today: DateParts = todayUtcDateParts(),
): WidgetSnapshot = WidgetSnapshot(
    year = today.year,
    month = today.month,
    day = today.day,
    palette = palette.toSnapshot(),
    cards = (listOf(WidgetSelection.Summary) + data.bots.map { WidgetSelection.OneBot(it.id) })
        .mapNotNull { cardOf(widgetContent(it, data, today)) },
)

private fun cardOf(content: WidgetContent): WidgetCard? = when (content) {
    WidgetContent.Unconfigured, WidgetContent.MissingBot -> null
    WidgetContent.NoBots -> WidgetCard(botId = null, title = WIDGET_ALL_BOTS, message = WIDGET_NO_BOTS)
    is WidgetContent.NoData -> WidgetCard(content.botId, content.name ?: WIDGET_ALL_BOTS, message = content.message)
    is WidgetContent.Figures -> WidgetCard(content.botId, content.title, figures = figuresOf(content))
}

private fun figuresOf(content: WidgetContent.Figures) = WidgetFigures(
    state = content.state,
    isProblem = content.problem != null,
    isStale = content.isStale,
    updatedAtMs = content.updatedAtMs,
    open = content.open.first().toSnapshot(signed = true),
    detail = content.detail,
    today = content.today.firstOrNull()?.toSnapshot(signed = true),
    balance = content.balance.first().toSnapshot(signed = false),
    chartLabel = content.chart?.label ?: if (content.isOff) "" else WIDGET_NOTHING_CLOSED,
    line = (content.chart as? WidgetChart.Line)?.points,
    bars = (content.chart as? WidgetChart.Bars)?.values,
    rows = content.rows.map { row ->
        SnapshotRow(
            botId = row.botId,
            title = row.title,
            detail = row.detail,
            profit = row.profit.toSnapshot(signed = true),
            ratio = row.ratio?.let { fmtSignedPct(it * 100) },
            isStale = row.isStale,
        )
    },
    noRowsText = content.noRowsText,
)

private fun CurrencyAmount.toSnapshot(signed: Boolean) = SnapshotAmount(
    text = widgetText(signed),
    number = widgetText(signed, withCurrency = false),
    sign = if (amount > 0) 1 else if (amount < 0) -1 else 0,
)

private fun WidgetPalette.toSnapshot() = SnapshotPalette(
    background.toSnapshot(), text.toSnapshot(), muted.toSnapshot(), divider.toSnapshot(),
    profit.toSnapshot(), loss.toSnapshot(), line.toSnapshot(),
)

private fun DayNightColor.toSnapshot() = SnapshotColor(day.toArgb() and 0xFFFFFF, night.toArgb() and 0xFFFFFF)
