package com.codeskraps.freqdroid.domain.model

enum class ChartType { LINE, BAR, SCATTER }

/**
 * How the chart draws one dataframe column (FreqUI's plot_config entry). The strategy computes
 * the column; the client only picks it and styles it. [hidden] keeps it in the set but off the
 * chart (the eye on the indicators sheet), so showing it again needs no refetch.
 */
data class IndicatorConfig(
    val color: String? = null,
    val type: ChartType = ChartType.LINE,
    val fillTo: String? = null,
    val fillColor: String? = null,
    val fillLabel: String? = null,
    val opacity: Float? = null,
    val lineStyle: String? = null,
    val lineWidth: Float? = null,
    val showMarkers: Boolean = false,
    val hidden: Boolean = false
)

/**
 * A set of indicators: on the price chart ([mainPlot]) and in panels below it ([subplots], by
 * panel name). As a saved template it has an [id] and a [name], and [botId] is the bot it was
 * saved on (null: saved before templates were per bot, offered on every bot).
 */
data class PlotConfig(
    val id: Long = 0,
    val name: String,
    val mainPlot: Map<String, IndicatorConfig> = emptyMap(),
    val subplots: Map<String, Map<String, IndicatorConfig>> = emptyMap(),
    val botId: Long? = null
)
