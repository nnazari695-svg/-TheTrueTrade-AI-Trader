package com.codeskraps.freqdroid.widget

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.widget.WIDGET_ALL_BOTS
import com.codeskraps.freqdroid.feature.common.widget.WIDGET_NOTHING_CLOSED
import com.codeskraps.freqdroid.feature.common.widget.WIDGET_NO_BOTS
import com.codeskraps.freqdroid.feature.common.widget.WidgetContent
import com.codeskraps.freqdroid.feature.common.widget.WidgetRow
import com.codeskraps.freqdroid.feature.common.widget.detail
import com.codeskraps.freqdroid.feature.common.widget.isOff
import com.codeskraps.freqdroid.feature.common.widget.isStale
import com.codeskraps.freqdroid.feature.common.widget.label
import com.codeskraps.freqdroid.feature.common.widget.message
import com.codeskraps.freqdroid.feature.common.widget.noRowsText
import com.codeskraps.freqdroid.feature.common.widget.state
import com.codeskraps.freqdroid.feature.common.widget.title
import com.codeskraps.freqdroid.feature.common.widget.widgetText

private val PaddingH = 14.dp
private val PaddingV = 12.dp
private val TitleSize = 14.sp
private val MetaSize = 12.sp

/** One row high and wide; narrower ones are [SmallCard]. */
private val StripMaxHeight = 110.dp
private val WideMinWidth = 220.dp
/** From three rows high there's room for the list. */
private val LargeMinHeight = 280.dp
/** The large size without its chart and list: padding, spacers and divider, then its four lines of text at 100% font size. */
private val LargeFixedHeight = 43.dp
private val LargeTextHeight = 80.dp
/** A list row: its padding, then its line of text at 100% font size. */
private val ListRowPadding = 10.dp
private val ListRowTextHeight = 19.dp
/** The chart never gets smaller than this while the list still has rows to show. */
private val LargeMinChartHeight = 48.dp

@Composable
internal fun BotWidgetContent(context: Context, appWidgetId: Int, content: WidgetContent, colors: WidgetColors) {
    when (content) {
        WidgetContent.Unconfigured -> MessageCard(
            title = "FreqDroid",
            message = "Tap to choose a bot",
            colors = colors,
            onClick = actionStartActivity(WidgetIntentHelper.buildConfigureIntent(context, appWidgetId))
        )
        WidgetContent.MissingBot -> MessageCard(
            title = "Bot removed",
            message = "Tap to choose another",
            colors = colors,
            onClick = actionStartActivity(WidgetIntentHelper.buildConfigureIntent(context, appWidgetId))
        )
        WidgetContent.NoBots -> MessageCard(
            title = WIDGET_ALL_BOTS,
            message = WIDGET_NO_BOTS,
            colors = colors,
            onClick = openAction(context, botId = null)
        )
        is WidgetContent.NoData -> MessageCard(
            title = content.name ?: WIDGET_ALL_BOTS,
            message = content.message,
            colors = colors,
            onClick = openAction(context, content.botId)
        )
        is WidgetContent.Figures -> {
            val size = LocalSize.current
            CardFrame(colors, openAction(context, content.botId)) {
                val card = Card(context, content, colors)
                when {
                    size.width < WideMinWidth -> SmallCard(card, size)
                    size.height < StripMaxHeight -> StripCard(card, size)
                    size.height < LargeMinHeight -> MediumCard(card, size)
                    else -> LargeCard(card, size)
                }
            }
        }
    }
}

private fun openAction(context: Context, botId: Long?): Action = actionStartActivity(
    if (botId == null) WidgetIntentHelper.buildSummaryIntent(context)
    else WidgetIntentHelper.buildBotIntent(context, botId)
)

/**
 * When the figures were fetched: the time today, else the day. Never "3m ago": nothing redraws the
 * widget while the phone is offline, so that would go on saying it.
 */
private fun fetchedAt(context: Context, ms: Long): String = DateUtils.formatDateTime(
    context, ms,
    if (DateUtils.isToday(ms)) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
)

/** What every size takes from the figures. */
private class Card(val context: Context, val figures: WidgetContent.Figures, val colors: WidgetColors) {
    val stateColor = if (figures.problem != null) colors.loss else colors.muted
    val time = fetchedAt(context, figures.updatedAtMs)

    val headline = figures.open.first()
    fun colorOf(amount: Double): ColorProvider = if (figures.isStale) colors.muted else colors.of(amount)
}

@Composable
private fun Label(text: String, color: ColorProvider, size: TextUnit = MetaSize, modifier: GlanceModifier = GlanceModifier) {
    Text(text = text, style = TextStyle(color = color, fontSize = size), maxLines = 1, modifier = modifier)
}

@Composable
private fun Strong(text: String, color: ColorProvider, size: TextUnit, modifier: GlanceModifier = GlanceModifier) {
    Text(
        text = text,
        style = TextStyle(color = color, fontSize = size, fontWeight = FontWeight.Bold),
        maxLines = 1,
        modifier = modifier
    )
}

/** "Live · 14:05", with what's wrong in the loss colour. */
@Composable
private fun StateAndTime(card: Card) {
    Row {
        Label(card.figures.state, card.stateColor)
        Label(" · ${card.time}", card.colors.muted)
    }
}

@Composable
private fun Header(card: Card) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Strong(card.figures.title, card.colors.text, TitleSize, GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.width(6.dp))
        StateAndTime(card)
    }
}

/** "Today +18.30 USDT", one amount per currency; [signed] ones are coloured. */
@Composable
private fun Amounts(card: Card, label: String, amounts: List<CurrencyAmount>, signed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("$label ", card.colors.muted)
        amounts.forEachIndexed { index, amount ->
            if (index > 0) Label(" · ", card.colors.muted)
            Strong(
                amount.widgetText(signed = signed),
                if (signed) card.colorOf(amount.amount) else card.colors.text,
                MetaSize
            )
        }
    }
}

@Composable
private fun Today(card: Card) {
    val today = card.figures.today.take(1)
    if (today.isNotEmpty()) Amounts(card, "Today", today, signed = true)
}

/** Two columns and up: the figures only. */
@Composable
private fun SmallCard(card: Card, size: DpSize) {
    // Without its currency where "+1,234.56 USDT" wouldn't fit.
    val headline = card.headline.widgetText(signed = true, withCurrency = size.width >= 140.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Strong(card.figures.title, card.colors.text, TitleSize)
        StateAndTime(card)
        Spacer(GlanceModifier.defaultWeight())
        if (size.height >= 130.dp) Label("Open profit", card.colors.muted)
        Strong(headline, card.colorOf(card.headline.amount), if (size.height >= 130.dp) 18.sp else 16.sp)
        if (size.height >= StripMaxHeight) Label(card.figures.detail, card.colors.muted)
        if (size.height >= 170.dp) {
            Spacer(GlanceModifier.height(6.dp))
            Today(card)
        }
    }
}

/** One row: the figures only, on two lines, or three where the launcher's rows are tall. */
@Composable
private fun StripCard(card: Card, size: DpSize) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Strong(card.figures.title, card.colors.text, TitleSize, GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            Strong(card.headline.widgetText(signed = true), card.colorOf(card.headline.amount), 16.sp)
        }
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StateAndTime(card)
            Spacer(GlanceModifier.defaultWeight())
            Label(card.figures.detail, card.colors.muted)
        }
        if (size.height >= 84.dp) {
            Spacer(GlanceModifier.height(4.dp))
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Today(card)
                Spacer(GlanceModifier.defaultWeight())
                if (size.width >= 300.dp) Amounts(card, "Balance", card.figures.balance.take(1), signed = false)
                else Label(card.figures.balance.first().widgetText(signed = false), card.colors.text)
            }
        }
    }
}

/** The headline, its details and today's profit, over the chart. */
@Composable
private fun HeadlineRows(card: Card) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Strong(
            card.headline.widgetText(signed = true),
            card.colorOf(card.headline.amount),
            20.sp,
            GlanceModifier.defaultWeight()
        )
        Today(card)
    }
}

@Composable
private fun Chart(card: Card, size: DpSize, modifier: GlanceModifier) {
    when (val chart = card.figures.chart) {
        null -> Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
            if (!card.figures.isOff) Label(WIDGET_NOTHING_CLOSED, card.colors.muted)
        }
        else -> ChartImage(card.context, chart, size, card.colors, chart.label, modifier)
    }
}

/** What the chart shows, and the balance. */
@Composable
private fun ChartFooter(card: Card) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(card.figures.chart?.label.orEmpty(), card.colors.muted, modifier = GlanceModifier.defaultWeight())
        Amounts(card, "Balance", card.figures.balance.take(1), signed = false)
    }
}

@Composable
private fun MediumCard(card: Card, size: DpSize) {
    val showDetail = size.height >= 150.dp
    val chartHeight = size.height - PaddingV * 2 - (if (showDetail) 90.dp else 72.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Header(card)
        HeadlineRows(card)
        if (showDetail) Label("Open profit · ${card.figures.detail}", card.colors.muted)
        Spacer(GlanceModifier.height(4.dp))
        Chart(
            card,
            DpSize(size.width - PaddingH * 2, chartHeight.coerceAtLeast(16.dp)),
            GlanceModifier.fillMaxWidth().defaultWeight()
        )
        Spacer(GlanceModifier.height(4.dp))
        ChartFooter(card)
    }
}

@Composable
private fun LargeCard(card: Card, size: DpSize) {
    // Text is in sp, so the phone's font size makes it taller. The list gets a height of whole rows
    // (at least one), sized for that font size, and the chart takes what's left: if the estimate
    // is off, the chart gives way, never a row.
    val fontScale = card.context.resources.configuration.fontScale.coerceAtLeast(1f)
    val rowHeight = ListRowPadding + ListRowTextHeight * fontScale
    val fixed = LargeFixedHeight + LargeTextHeight * fontScale
    val rowCount = card.figures.rows.size
    val listHeight = if (rowCount == 0) rowHeight else {
        val fit = ((size.height - fixed - LargeMinChartHeight) / rowHeight).toInt()
        rowHeight * fit.coerceIn(1, rowCount)
    }
    val chartHeight = (size.height - fixed - listHeight).coerceAtLeast(16.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Header(card)
        HeadlineRows(card)
        Label("Open profit · ${card.figures.detail}", card.colors.muted)
        Spacer(GlanceModifier.height(6.dp))
        Chart(
            card,
            DpSize(size.width - PaddingH * 2, chartHeight),
            GlanceModifier.fillMaxWidth().defaultWeight()
        )
        Spacer(GlanceModifier.height(4.dp))
        ChartFooter(card)
        Spacer(GlanceModifier.height(8.dp))
        Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(card.colors.divider)) {}
        if (card.figures.rows.isEmpty()) {
            Box(modifier = GlanceModifier.fillMaxWidth().height(listHeight), contentAlignment = Alignment.CenterStart) {
                Label(card.figures.noRowsText, card.colors.muted)
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().height(listHeight)) {
                items(card.figures.rows) { row -> ListRow(card, row, rowHeight) }
            }
        }
    }
}

@Composable
private fun ListRow(card: Card, row: WidgetRow, height: Dp) {
    val color = if (row.isStale) card.colors.muted else card.colors.of(row.profit.amount)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(height).clickable(openAction(card.context, row.botId)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Strong(row.title, card.colors.text, 13.sp)
            if (row.detail.isNotEmpty()) Label("  ${row.detail}", card.colors.muted)
        }
        // As a position card: the percentage first, then the amount.
        val ratio = row.ratio
        if (ratio != null) {
            Strong(fmtSignedPct(ratio * 100), color, 13.sp)
            Label("  ${row.profit.widgetText(signed = true)}", color)
        } else {
            Strong(row.profit.widgetText(signed = true), color, 13.sp)
        }
    }
}

@Composable
private fun MessageCard(title: String, message: String, colors: WidgetColors, onClick: Action) {
    CardFrame(colors, onClick) {
        Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Strong(title, colors.text, TitleSize)
            Spacer(GlanceModifier.height(4.dp))
            Text(text = message, style = TextStyle(color = colors.muted, fontSize = 13.sp))
        }
    }
}

@Composable
private fun CardFrame(colors: WidgetColors, onClick: Action, content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(colors.background)
            .padding(horizontal = PaddingH, vertical = PaddingV)
            .clickable(onClick)
    ) { content() }
}
