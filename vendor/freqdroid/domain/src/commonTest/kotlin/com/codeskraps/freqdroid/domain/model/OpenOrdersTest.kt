package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenOrdersTest {

    private fun trade(
        id: Int = 1,
        amount: Double,
        isOpen: Boolean = true,
        openRate: Double = 3.1744,
        currentRate: Double? = 3.3376,
        openOrders: List<OpenOrder> = emptyList()
    ) = Trade(
        botId = 1, tradeId = id, pair = "NEAR/USDC:USDC", stakeAmount = 15.0, amount = amount,
        openDate = "2026-12-01 18:00:00", closeDate = null, openRate = openRate, closeRate = null,
        profitAbs = 0.0, profitRatio = 0.0, isOpen = isOpen, leverage = 1.0, isShort = false,
        enterTag = "ladder", exitReason = null, currentRate = currentRate, hasOpenOrders = true,
        openOrders = openOrders
    )

    private fun order(id: String, tradeId: Int, price: Double, currentRate: Double? = 100.0, side: String = "buy") =
        OpenOrder(
            botId = 1, tradeId = tradeId, pair = "X", isShort = false, orderId = id, side = side,
            orderType = "limit", remaining = 1.0, price = price, orderTimestamp = 0L, orderTag = null,
            currentRate = currentRate
        )

    @Test
    fun openTradeWithoutFillsIsPendingEntry() {
        assertTrue(trade(amount = 0.0).isPendingEntry)
        assertFalse(trade(amount = 4.7).isPendingEntry)
        assertFalse(trade(amount = 0.0, isOpen = false).isPendingEntry)
    }

    @Test
    fun positionsAreTheTradesWithAFill() {
        val trades = listOf(trade(1, 0.0), trade(2, 4.7), trade(3, 0.0))
        assertEquals(listOf(2), trades.positions().map { it.tradeId })
    }

    @Test
    fun distanceIsNegativeForABuyWaitingBelowThePrice() {
        val ratio = assertNotNull(order("a", 1, price = 95.0).distanceRatio)
        assertEquals(-0.05, ratio, 1e-9)
        assertNull(order("a", 1, price = 95.0, currentRate = null).distanceRatio)
    }

    @Test
    fun entrySideDependsOnDirection() {
        assertTrue(order("a", 1, 95.0).isEntry)
        assertFalse(order("a", 1, 95.0, side = "sell").isEntry)
        assertTrue(order("a", 1, 95.0, side = "sell").copy(isShort = true).isEntry)
    }

    @Test
    fun openOrdersAreSortedClosestToFillFirst() {
        val trades = listOf(
            trade(1, 4.7, openOrders = listOf(order("far", 1, 80.0))),
            trade(2, 4.7, openOrders = listOf(order("near", 2, 99.0), order("noRate", 2, 90.0, currentRate = null))),
            trade(3, 4.7, openOrders = listOf(order("mid", 3, 105.0)))
        )
        assertEquals(listOf("near", "mid", "far", "noRate"), trades.openOrders().map { it.orderId })
    }

    @Test
    fun pendingEntryWithoutLiveOrdersStillListsAnOrder() {
        // Before the first /status after app start the live orders are empty.
        val orders = listOf(trade(28, amount = 0.0)).openOrders()
        val order = orders.single()
        assertEquals(28, order.tradeId)
        assertEquals(3.1744, order.price)
        assertTrue(order.isEntry)
        assertEquals(15.0 / 3.1744, order.remaining, 1e-9)
        assertEquals("ladder", order.orderTag)
    }

    @Test
    fun filledTradeWithoutOrdersListsNone() {
        assertTrue(listOf(trade(amount = 4.7)).openOrders().isEmpty())
    }

    @Test
    fun entryOrderStakeCountsEveryOpenEntryOrder() {
        val trades = listOf(
            // A position with two ladder steps resting (1.0 left each, at 95 and 90) and a limit exit.
            trade(1, 4.7, openOrders = listOf(order("a", 1, 95.0), order("b", 1, 90.0), order("x", 1, 120.0, side = "sell"))),
            // Waiting for its first entry, live order known: 1.0 at 99.
            trade(2, 0.0, openOrders = listOf(order("c", 2, 99.0))),
            // Waiting for its first entry before the first /status: its own stake.
            trade(3, 0.0),
            // A position with nothing resting.
            trade(4, 4.7)
        )
        assertEquals(95.0 + 90.0 + 99.0 + 15.0, trades.openEntryOrderStake(), 1e-9)
        assertEquals(30.0, trades.positionStake(), 1e-9)
    }

    @Test
    fun entryOrderStakeIsOverLeverage() {
        val trades = listOf(trade(1, 4.7, openOrders = listOf(order("a", 1, 100.0))).copy(leverage = 5.0))
        assertEquals(20.0, trades.openEntryOrderStake(), 1e-9)
    }
}
