package com.codeskraps.freqdroid.domain.chart

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.PlotConfig

/**
 * Indicator pane (subplot) heights the user dragged on a bot's chart, as shares of the chart's
 * height by subplot name. One set per bot, as the indicators are, kept across restarts; the
 * bot's row goes with it (`BotLocalDataSource.deleteBot`).
 */
fun subplotHeightsKey(botId: Long): String = "chart_subplot_heights_$botId"

/** The app-wide key from before heights were per bot; dropped on first read. */
private const val LEGACY_KEY = "chart_subplot_heights"

/**
 * [botId]'s saved heights, if they were saved for the subplots [config] has now. When the
 * subplots changed (a template loaded, a panel added or removed), the saved heights are cleared
 * and every pane goes back to its default height.
 */
fun SettingsLocalDataSource.subplotHeightsFor(botId: Long, config: PlotConfig?): Map<String, Float> {
    if (getString(LEGACY_KEY, "").isNotEmpty()) putString(LEGACY_KEY, "")
    val key = subplotHeightsKey(botId)
    val saved = decodeSubplotHeights(getString(key, ""))
    if (saved.isEmpty()) return saved
    if (saved.keys == config?.subplots?.keys.orEmpty()) return saved
    putString(key, "")
    return emptyMap()
}

fun SettingsLocalDataSource.saveSubplotHeights(botId: Long, heights: Map<String, Float>) {
    putString(subplotHeightsKey(botId), encodeSubplotHeights(heights))
}

// One "height=name" line per subplot. The height goes first, so a name may contain '='.
internal fun encodeSubplotHeights(heights: Map<String, Float>): String =
    heights.entries.joinToString("\n") { (name, height) -> "$height=$name" }

internal fun decodeSubplotHeights(text: String): Map<String, Float> =
    text.lineSequence().mapNotNull { line ->
        val eq = line.indexOf('=')
        if (eq <= 0) return@mapNotNull null
        val height = line.substring(0, eq).toFloatOrNull() ?: return@mapNotNull null
        line.substring(eq + 1) to height
    }.toMap()
