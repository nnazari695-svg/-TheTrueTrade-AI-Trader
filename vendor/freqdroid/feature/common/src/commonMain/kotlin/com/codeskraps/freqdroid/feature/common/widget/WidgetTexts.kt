package com.codeskraps.freqdroid.feature.common.widget

import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct

// The widgets' wording, the same on Android and iPhone.

const val WIDGET_ALL_BOTS = "All bots"
const val WIDGET_NOTHING_CLOSED = "No trades closed lately"

fun WidgetProblem.label(): String = when (this) {
    WidgetProblem.Offline -> "Offline"
    WidgetProblem.Unauthorized -> "Unauthorized"
    WidgetProblem.TurnedOff -> "Off"
    is WidgetProblem.SomeOffline -> "$online/$total online"
}

/** Under the name of a widget that has no figures. */
val WidgetContent.NoData.message: String get() = problem?.label() ?: "Waiting for data"
const val WIDGET_NO_BOTS = "No bots turned on"

val WidgetContent.Figures.title: String get() = name ?: WIDGET_ALL_BOTS

/** One bot that doesn't answer: its figures are the last ones seen, so they aren't coloured. */
val WidgetContent.Figures.isStale: Boolean get() = botId != null && problem != null

/** A bot turned off has no trades to show: they're read for the enabled bots only. */
val WidgetContent.Figures.isOff: Boolean get() = problem == WidgetProblem.TurnedOff

/** What's wrong, else "Live" or "Dry"; for all bots "2 live" or "2 dry": with both kinds only the live ones are counted. */
val WidgetContent.Figures.state: String
    get() = problem?.label()
        ?: if (botId == null) "$botCount ${if (isLive) "live" else "dry"}"
        else if (isLive) "Live" else "Dry"

/** The other currencies' open profit, or the percentage, and how many trades are open. */
val WidgetContent.Figures.detail: String
    get() = listOfNotNull(
        openRatio?.let { fmtSignedPct(it * 100) },
        open.drop(1).takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.widgetText(signed = true) },
        if (isOff) null else (maxOpen?.let { "$openCount/$it" } ?: "$openCount") + " open",
    ).joinToString(" · ")

/** In place of the large widget's list when it's empty. */
val WidgetContent.Figures.noRowsText: String
    get() = if (isOff) "Turn the bot on to see its trades" else "No open trades"

val WidgetChart.label: String
    get() = when (this) {
        is WidgetChart.Line -> "Closed, $WIDGET_CHART_DAYS days"
        is WidgetChart.Bars -> "Closed per day, $currency"
    }
