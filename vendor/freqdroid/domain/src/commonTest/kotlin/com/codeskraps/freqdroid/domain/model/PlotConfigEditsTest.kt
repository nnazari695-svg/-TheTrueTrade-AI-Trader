package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlotConfigEditsTest {

    private val line = IndicatorConfig(color = "#2196F3")
    private val plot = PlotConfig(
        name = "",
        mainPlot = mapOf("ema" to line),
        subplots = mapOf("RSI" to mapOf("rsi" to line), "MACD" to mapOf("macd" to line, "macdsignal" to line))
    )

    @Test
    fun addingToANewPanelMakesIt() {
        val added = plot.withIndicator(Panel.Sub("ATR"), "atr", line)
        assertEquals(listOf("RSI", "MACD", "ATR"), added.subplots.keys.toList())
        assertEquals(line, added.indicator(Panel.Sub("ATR"), "atr"))
        assertEquals(line, plot.withIndicator(Panel.Main, "sma", line).mainPlot["sma"])
    }

    @Test
    fun removingAPanelsLastIndicatorDropsThePanel() {
        val removed = plot.withoutIndicator(Panel.Sub("RSI"), "rsi")
        assertEquals(setOf("MACD"), removed.subplots.keys)
        assertEquals(setOf("macdsignal"), removed.withoutIndicator(Panel.Sub("MACD"), "macd").subplots["MACD"]?.keys)
        assertTrue(plot.withoutIndicator(Panel.Main, "ema").mainPlot.isEmpty())
    }

    @Test
    fun hiddenIndicatorsAreFetchedButNotDrawn() {
        val hidden = plot
            .updateIndicator(Panel.Sub("RSI"), "rsi") { it.copy(hidden = true) }
            .updateIndicator(Panel.Main, "ema") { it.copy(hidden = true) }
        assertEquals(setOf("ema", "rsi", "macd", "macdsignal"), hidden.columns)
        val visible = hidden.visible()
        assertTrue(visible.mainPlot.isEmpty())
        assertEquals(setOf("MACD"), visible.subplots.keys)
    }

    @Test
    fun updatingAnIndicatorThatIsntThereChangesNothing() {
        assertEquals(plot, plot.updateIndicator(Panel.Main, "rsi") { it.copy(color = "#fff") })
    }

    @Test
    fun theStrategysPlaceComesFirst() {
        assertEquals(Panel.Main, plot.placeOf("ema"))
        assertEquals(Panel.Sub("MACD"), plot.placeOf("macdsignal"))
        assertNull(plot.placeOf("volume"))
        assertNull((null as PlotConfig?).placeOf("ema"))
    }

    @Test
    fun indicatorsListThePriceChartFirst() {
        assertEquals(listOf("ema", "rsi", "macd", "macdsignal"), plot.indicators.map { it.column })
        assertTrue(PlotConfig(name = "", subplots = mapOf("x" to emptyMap())).isEmpty)
    }

    @Test
    fun columnsGroupByTag() {
        val groups = groupByTag(
            listOf(
                "macd", "macdsignal", "macdhist", "bb_lowerband", "bb_middleband", "bb_upperband",
                "ema20", "ema200", "rsi", "enter_long", "enter_tag", "_x"
            )
        )
        assertEquals(listOf("macd", "macdsignal", "macdhist"), groups["macd"])
        assertEquals(listOf("bb_lowerband", "bb_middleband", "bb_upperband"), groups["bb"])
        assertEquals(listOf("ema20"), groups["ema20"])
        assertEquals(listOf("ema200"), groups["ema200"])
        assertEquals(listOf("enter_long", "enter_tag"), groups["enter"])
        assertEquals(listOf("_x"), groups["_x"])
        // Without macd itself, macdsignal is an indicator of its own.
        assertEquals(setOf("macdsignal"), groupByTag(listOf("macdsignal")).keys)
    }

    @Test
    fun theChartsIndicatorsArePerPanelAndTag() {
        val groups = plot.groups
        assertEquals(listOf("ema", "rsi", "macd"), groups.map { it.tag })
        assertEquals(listOf("macd", "macdsignal"), groups.last().columns)
        assertEquals(Panel.Sub("MACD"), groups.last().panel)

        val withoutMacd = plot.withoutGroup(groups.last())
        assertEquals(setOf("RSI"), withoutMacd.subplots.keys)
    }

    @Test
    fun anIndicatorIsHiddenWhenAllItsLinesAre() {
        val one = plot.updateIndicator(Panel.Sub("MACD"), "macd") { it.copy(hidden = true) }
        assertEquals(false, one.groups.last().hidden)
        val both = one.updateIndicator(Panel.Sub("MACD"), "macdsignal") { it.copy(hidden = true) }
        assertEquals(true, both.groups.last().hidden)
    }
}
