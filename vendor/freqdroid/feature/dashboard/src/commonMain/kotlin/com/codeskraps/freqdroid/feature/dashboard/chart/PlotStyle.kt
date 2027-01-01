package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.indicators
import kotlin.math.abs

/*
 * How the indicators sheet's choices map to a plot config entry (FreqUI's format, which ChartLib
 * draws): the colours on offer, four widths and three line styles, as on Hyprr.
 */

/** The colours on offer; a new indicator takes the first one not on the chart yet. */
internal val PLOT_PALETTE = listOf(
    "#2196F3", "#FF9800", "#4CAF50", "#E91E63", "#9C27B0",
    "#00BCD4", "#FFEB3B", "#F44336", "#8BC34A", "#FFFFFF"
)

internal fun nextPaletteColor(plot: PlotConfig): String {
    val used = plot.indicators.mapNotNull { it.config.color?.uppercase() }.toSet()
    return PLOT_PALETTE.firstOrNull { it !in used } ?: PLOT_PALETTE[plot.indicators.size % PLOT_PALETTE.size]
}

internal const val MAX_WIDTH_LEVEL = 4

/**
 * The lineWidth (dp) each level draws with. Level 1 is ChartLib's default (no width), a hairline;
 * dots draw at radius width × 1.2, so theirs give 1.5 to 4.5 dp dots.
 */
private val LINE_WIDTHS = mapOf(1 to null, 2 to 1.5f, 3 to 2.5f, 4 to 3.5f)
private val DOT_WIDTHS = mapOf(1 to 1.25f, 2 to 2.1f, 3 to 2.9f, 4 to 3.75f)

/** The level closest to [config]'s width; a width from FreqUI's own config lands on the nearest. */
internal fun widthLevel(config: IndicatorConfig): Int {
    val dots = config.type == ChartType.SCATTER
    val width = config.lineWidth ?: return if (dots) 2 else 1
    val levels = if (dots) DOT_WIDTHS else LINE_WIDTHS
    return levels.minBy { (_, w) -> abs((w ?: 1f) - width) }.key
}

internal fun IndicatorConfig.withWidthLevel(level: Int): IndicatorConfig = copy(
    lineWidth = if (type == ChartType.SCATTER) DOT_WIDTHS[level] else LINE_WIDTHS[level]
)

/** A type change keeps the width level: dots and lines measure it differently. */
internal fun IndicatorConfig.withType(newType: ChartType): IndicatorConfig =
    if (newType == type) this else copy(type = newType).withWidthLevel(widthLevel(this))

enum class StrokeStyle(val label: String, internal val value: String?) {
    SOLID("Solid", null),
    DASHED("Dashed", "dash"),
    DOTTED("Dotted", "dot")
}

/** As the chart reads it: nothing or "solid" is solid, "dot" dotted, any other dash dashed. */
internal fun strokeStyle(config: IndicatorConfig): StrokeStyle = when (config.lineStyle?.lowercase()) {
    null, "", "solid" -> StrokeStyle.SOLID
    "dot" -> StrokeStyle.DOTTED
    else -> StrokeStyle.DASHED
}
