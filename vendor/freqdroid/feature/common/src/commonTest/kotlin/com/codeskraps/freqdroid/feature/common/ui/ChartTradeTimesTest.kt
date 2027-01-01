package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.chartlib.model.ChartOrder
import com.codeskraps.chartlib.util.parseIsoToMs
import com.codeskraps.freqdroid.domain.model.TradeOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChartTradeTimesTest {

    private val entry = ChartOrder(timestampMs = 1_000, price = 10.0, isEntry = true)
    private val partialExit = ChartOrder(timestampMs = 2_000, price = 11.0, isEntry = false)
    private val finalExit = ChartOrder(timestampMs = 3_973, price = 12.0, isEntry = false)

    @Test
    fun openTradeHasNoCloseTime() {
        assertNull(chartCloseTimestampMs(null, listOf(entry)))
    }

    @Test
    fun closedTradeClosesAtItsLastExitFill() {
        assertEquals(3_973, chartCloseTimestampMs("2026-11-05 12:57:27", listOf(entry, partialExit, finalExit)))
    }

    @Test
    fun closedTradeWithoutExitOrdersUsesCloseDate() {
        val closeDate = "2026-11-05 12:57:27"
        assertEquals(parseIsoToMs(closeDate), chartCloseTimestampMs(closeDate, listOf(entry)))
    }

    private fun order(side: String, placed: Long?, filledAt: Long?, filled: Double = 1.0, open: Boolean = false) =
        TradeOrder("o$placed", side, amount = 1.0, safePrice = 10.0, orderTimestamp = placed, orderTag = null,
            isOpen = open, filled = filled, orderFilledTimestamp = filledAt)

    @Test
    fun aLimitOrderIsMarkedWhereItFilledNotWhereItWasPlaced() {
        val marks = chartOrders(listOf(order("buy", placed = 1_000, filledAt = 7_201_000)), isShort = false)
        assertEquals(listOf(7_201_000L), marks.map { it.timestampMs })
        assertEquals(listOf(true), marks.map { it.isEntry })
    }

    @Test
    fun withoutAFillTimeThePlacedTimeStands() {
        assertEquals(listOf(5_000L), chartOrders(listOf(order("sell", placed = 5_000, filledAt = null)), isShort = false).map { it.timestampMs })
    }

    @Test
    fun cancelledUnfilledOrdersAreLeftOutAndPartFilledOpenOnesKept() {
        val marks = chartOrders(
            listOf(
                order("buy", placed = 1_000, filledAt = null, filled = 0.0),                // cancelled, nothing filled
                order("buy", placed = 2_000, filledAt = 3_000, filled = 0.4, open = true),  // still open, part filled
            ),
            isShort = false
        )
        assertEquals(listOf(3_000L), marks.map { it.timestampMs })
    }

    @Test
    fun fillsComeInFillOrderSoTheLastExitClosesTheTrade() {
        // The second exit was placed first but filled last.
        val marks = chartOrders(
            listOf(order("buy", 1_000, 1_000), order("sell", 2_000, 9_000), order("sell", 3_000, 4_000)),
            isShort = false
        )
        assertEquals(listOf(1_000L, 4_000L, 9_000L), marks.map { it.timestampMs })
        assertEquals(9_000L, chartCloseTimestampMs("2026-11-05 12:57:27", marks))
    }

    @Test
    fun aShortEntersOnASell() {
        assertEquals(listOf(true, false), chartOrders(listOf(order("sell", 1, 1), order("buy", 2, 2)), isShort = true).map { it.isEntry })
    }
}
