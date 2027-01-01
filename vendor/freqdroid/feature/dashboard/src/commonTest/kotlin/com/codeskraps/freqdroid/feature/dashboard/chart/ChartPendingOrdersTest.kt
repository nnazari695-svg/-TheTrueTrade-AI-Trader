package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.TradeOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChartPendingOrdersTest {

    private fun trade(
        id: Int,
        isOpen: Boolean,
        amount: Double = 1.0,
        isShort: Boolean = false,
        openOrders: List<OpenOrder> = emptyList()
    ) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 10.0, amount = amount,
        openDate = "2026-12-01 18:00:00", closeDate = if (isOpen) null else "2026-12-02 18:00:00",
        openRate = 100.0, closeRate = if (isOpen) null else 101.0, profitAbs = 0.0, profitRatio = 0.0,
        isOpen = isOpen, leverage = 1.0, isShort = isShort, enterTag = null, exitReason = null,
        currentRate = 100.0, openOrders = openOrders
    )

    private fun order(price: Double, side: String = "buy", tag: String? = null) = OpenOrder(
        botId = 1, tradeId = 3, pair = "BTC/USDT", isShort = false, orderId = "o$price", side = side,
        orderType = "limit", remaining = 1.0, price = price, orderTimestamp = 0L, orderTag = tag,
        currentRate = 100.0
    )

    @Test
    fun withoutStatusTheCacheIsUsedAsItIs() {
        val cached = listOf(trade(1, isOpen = false), trade(2, isOpen = true))
        assertEquals(cached, chartTradesOf(cached, live = null))
    }

    @Test
    fun aTradeJustOpenedOnTheBotIsMarkedBeforeTheCacheHasIt() {
        val cached = listOf(trade(1, isOpen = false))
        val live = listOf(trade(2, isOpen = true))
        assertEquals(listOf(1, 2), chartTradesOf(cached, live).map { it.tradeId })
    }

    @Test
    fun aCachedOpenRowTheBotNoLongerHasIsLeftOut() {
        val cached = listOf(trade(1, isOpen = false), trade(2, isOpen = true))
        val live = listOf(trade(3, isOpen = true))
        assertEquals(listOf(1, 3), chartTradesOf(cached, live).map { it.tradeId })
    }

    @Test
    fun theLiveRowReplacesTheCachedOne() {
        val cached = listOf(trade(2, isOpen = true))
        val live = listOf(trade(2, isOpen = true, openOrders = listOf(order(95.0))))
        assertEquals(live, chartTradesOf(cached, live))
    }

    @Test
    fun linesAreTheStatusOpenOrders() {
        val live = listOf(trade(3, isOpen = true, openOrders = listOf(order(95.0, tag = "dca"), order(110.0, side = "sell"))))
        val levels = pendingOrderLevels(live)
        assertEquals(listOf(95.0, 110.0), levels.map { it.price }.sorted())
        assertTrue(levels.single { it.price == 95.0 }.isEntry)
        assertEquals("dca", levels.single { it.price == 95.0 }.label)
        assertTrue(!levels.single { it.price == 110.0 }.isEntry)
    }

    @Test
    fun aWaitingEntryWithoutOrdersYetStillGetsItsLine() {
        val live = listOf(trade(3, isOpen = true, amount = 0.0))
        assertEquals(listOf(100.0), pendingOrderLevels(live).map { it.price })
    }

    @Test
    fun aShortWaitingForItsEntryGetsAShortLine() {
        val live = listOf(trade(3, isOpen = true, amount = 0.0, isShort = true))
        val level = pendingOrderLevels(live).single()
        assertTrue(level.isShort)
        assertTrue(level.isEntry)
    }

    @Test
    fun fromADetailAStoplossOrderIsNoLine() {
        val detail = TradeDetail(
            tradeId = 3, pair = "BTC/USDT", isOpen = true, isShort = false, openDate = "", openDateTimestamp = null,
            enterTag = null, stakeAmount = 10.0, leverage = 1.0, amount = 1.0, openRate = 100.0, closeRate = null,
            closeDate = null, closeDateTimestamp = null, exitReason = null, profitRatio = 0.0, profitAbs = 0.0,
            minRate = null, maxRate = null, feeOpen = null, feeOpenCost = null, feeOpenCurrency = null,
            feeClose = null, feeCloseCost = null, feeCloseCurrency = null, stopLossAbs = 90.0, stopLossRatio = null,
            initialStopLossAbs = null, initialStopLossRatio = null, openTradeValue = null, tradingMode = null,
            fundingFees = null, interestRate = null, liquidationPrice = null,
            orders = listOf(
                TradeOrder("a", "buy", 1.0, 100.0, 0L, null, isOpen = false),
                TradeOrder("b", "buy", 1.0, 95.0, 0L, null, isOpen = true),
                TradeOrder("c", "stoploss", 1.0, 90.0, 0L, null, isOpen = true)
            )
        )
        assertEquals(listOf(95.0), pendingOrderLevels(detail).map { it.price })
    }
}
