package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlotStyleTest {

    @Test
    fun widthLevelsRoundTrip() {
        (1..MAX_WIDTH_LEVEL).forEach { level ->
            assertEquals(level, widthLevel(IndicatorConfig().withWidthLevel(level)))
            assertEquals(level, widthLevel(IndicatorConfig(type = ChartType.SCATTER).withWidthLevel(level)))
        }
        assertNull(IndicatorConfig().withWidthLevel(1).lineWidth)
    }

    @Test
    fun aWidthFromElsewhereLandsOnTheNearestLevel() {
        assertEquals(1, widthLevel(IndicatorConfig()))
        assertEquals(2, widthLevel(IndicatorConfig(type = ChartType.SCATTER)))
        assertEquals(3, widthLevel(IndicatorConfig(lineWidth = 2.3f)))
        assertEquals(4, widthLevel(IndicatorConfig(lineWidth = 8f)))
    }

    @Test
    fun changingTypeKeepsTheLevel() {
        val thick = IndicatorConfig().withWidthLevel(3)
        val dots = thick.withType(ChartType.SCATTER)
        assertEquals(3, widthLevel(dots))
        assertEquals(2.9f, dots.lineWidth)
        assertEquals(thick, thick.withType(ChartType.LINE))
    }

    @Test
    fun strokeStylesReadAsTheChartDraws() {
        assertEquals(StrokeStyle.SOLID, strokeStyle(IndicatorConfig()))
        assertEquals(StrokeStyle.SOLID, strokeStyle(IndicatorConfig(lineStyle = "solid")))
        assertEquals(StrokeStyle.DOTTED, strokeStyle(IndicatorConfig(lineStyle = "dot")))
        assertEquals(StrokeStyle.DASHED, strokeStyle(IndicatorConfig(lineStyle = "dashdot")))
    }

    @Test
    fun aNewIndicatorTakesTheFirstFreeColour() {
        val plot = PlotConfig(name = "", mainPlot = mapOf("a" to IndicatorConfig(color = "#2196f3")))
        assertEquals("#FF9800", nextPaletteColor(plot))
        assertEquals(PLOT_PALETTE.first(), nextPaletteColor(PlotConfig(name = "")))
    }
}
