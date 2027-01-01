package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** `GET /plot_config`: the strategy's `plot_config`. */
fun JsonObject.toPlotConfig(): PlotConfig = PlotConfig(
    name = "Strategy",
    mainPlot = this["main_plot"]?.jsonObject?.toIndicatorMap().orEmpty(),
    subplots = this["subplots"]?.jsonObject?.entries?.associate { (name, value) ->
        name to value.jsonObject.toIndicatorMap()
    }.orEmpty()
)

private fun JsonObject.toIndicatorMap(): Map<String, IndicatorConfig> {
    return entries.associate { (key, value) ->
        val indicatorObj = value as? JsonObject
        val color = indicatorObj?.get("color")?.jsonPrimitive?.contentOrNull
        val type = indicatorObj?.get("type")?.jsonPrimitive?.contentOrNull
            ?.uppercase()
            ?.let { runCatching { ChartType.valueOf(it) }.getOrNull() }
            ?: ChartType.LINE
        val fillTo = indicatorObj?.get("fill_to")?.jsonPrimitive?.contentOrNull
        val fillColor = indicatorObj?.get("fill_color")?.jsonPrimitive?.contentOrNull
        val fillLabel = indicatorObj?.get("fill_label")?.jsonPrimitive?.contentOrNull
        val plotly = indicatorObj?.get("plotly") as? JsonObject
        val plotlyLine = plotly?.get("line") as? JsonObject
        val opacity = plotly?.get("opacity")?.jsonPrimitive?.floatOrNull
        val lineStyle = plotlyLine?.get("dash")?.jsonPrimitive?.contentOrNull
        val lineWidth = plotlyLine?.get("width")?.jsonPrimitive?.floatOrNull
        val mode = plotly?.get("mode")?.jsonPrimitive?.contentOrNull
        val showMarkers = mode?.contains("markers", ignoreCase = true) == true
        key to IndicatorConfig(
            color = color,
            type = type,
            fillTo = fillTo,
            fillColor = fillColor,
            fillLabel = fillLabel,
            opacity = opacity,
            lineStyle = lineStyle,
            lineWidth = lineWidth,
            showMarkers = showMarkers
        )
    }
}
