package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.text.TextLayoutResult

/**
 * A line chart's margins, in px, sized to its axis labels so the drawing fills its box: the widest
 * y label starts at the left edge, the grid lines end at the right edge, the x labels end at the
 * bottom edge, and the top label (centred on the top grid line) just fits at the top. A dot on the
 * last point may overhang the right edge by its radius; Canvas doesn't clip.
 *
 * @param yLabels the measured y-axis labels; the x labels are the same style, so the same height
 * @param labelGap space between a label and the plot
 */
internal class ChartMargins(yLabels: List<TextLayoutResult>, labelGap: Float) {
    private val labelHeight = yLabels.maxOfOrNull { it.size.height }?.toFloat() ?: 0f

    val left: Float = (yLabels.maxOfOrNull { it.size.width }?.toFloat() ?: 0f) + labelGap
    val top: Float = labelHeight / 2f
    val right: Float = 0f
    val bottom: Float = labelHeight + labelGap
}
