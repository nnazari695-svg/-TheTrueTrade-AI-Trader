package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TradeOrderGroupsTest {

    private fun order(id: String, amount: Double = 1.0, isOpen: Boolean = false, filled: Double = if (isOpen) 0.0 else amount) =
        TradeOrder(
            orderId = id, side = "buy", amount = amount, safePrice = 1.0, orderTimestamp = null,
            orderTag = null, isOpen = isOpen, filled = filled
        )

    @Test
    fun openFilledAndCancelledKeepTheirPlaceInTheTrade() {
        val groups = listOf(
            order("entry"),
            order("dca-cancelled", filled = 0.0),
            order("dca-partly", filled = 0.4),
            order("exit", isOpen = true),
        ).grouped()

        assertEquals(listOf(3 to "exit"), groups.open.map { it.index to it.value.orderId })
        assertEquals(listOf(0 to "entry", 2 to "dca-partly"), groups.filled.map { it.index to it.value.orderId })
        assertEquals(listOf(1 to "dca-cancelled"), groups.cancelled.map { it.index to it.value.orderId })
    }

    @Test
    fun aPartlyFilledOpenOrderStaysOpen() {
        val groups = listOf(order("entry", isOpen = true, filled = 0.5)).grouped()
        assertEquals(1, groups.open.size)
        assertEquals(0, groups.filled.size + groups.cancelled.size)
    }

    @Test
    fun withoutAFilledAmountAClosedOrderCountsAsFilled() {
        val o = TradeOrder("x", "buy", 2.0, 1.0, null, null, isOpen = false)
        assertEquals(2.0, o.filled)
        assertEquals(listOf("x"), listOf(o).grouped().filled.map { it.value.orderId })
    }

    @Test
    fun aFilledOrderIsListedWithItsFillTimeAndTheOthersWithWhenTheyWerePlaced() {
        val filled = order("entry").copy(orderTimestamp = 1_000L, orderFilledTimestamp = 5_000L)
        assertEquals(5_000L, filled.listedTimestamp)
        assertEquals(1_000L, filled.copy(orderFilledTimestamp = null).listedTimestamp)
        assertEquals(1_000L, filled.copy(isOpen = true, filled = 0.5).listedTimestamp)
        assertEquals(1_000L, filled.copy(filled = 0.0, orderFilledTimestamp = null).listedTimestamp)
    }
}
