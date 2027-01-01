package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class GetCachedTradeDetailUseCaseTest {

    private fun trade(id: Int, botId: Long = 1) = Trade(
        botId = botId, tradeId = id, pair = "BTC/USDT", stakeAmount = 99.7, amount = 0.002,
        openDate = "2026-12-12 20:39:33", closeDate = "2026-12-12 20:39:57", openRate = 47719.31,
        closeRate = 47719.3, profitAbs = -0.2, profitRatio = -0.002, isOpen = false, leverage = 1.0,
        isShort = false, enterTag = "force_entry", exitReason = "force_exit", feeOpenCost = 0.1,
        feeOpenCurrency = "USDT"
    )

    private fun fill(order: String, ts: Long, tradeId: Int = 13) = Fill(
        botId = 1, tradeId = tradeId, pair = "BTC/USDT", isShort = false, orderId = order,
        side = "buy", amount = 0.001, safePrice = 47719.0, orderTimestamp = ts, orderTag = null
    )

    @Test
    fun cachedTradeWithItsFillsOldestFirst() = runTest {
        val local = FakeTradeLocal()
        local.saveTrades(listOf(trade(13), trade(13, botId = 2), trade(14)))
        local.saveFills(listOf(fill("b", 200), fill("a", 100), fill("c", 50, tradeId = 14)))

        val detail = GetCachedTradeDetailUseCase(local)(1, 13)!!

        assertEquals(13, detail.tradeId)
        assertEquals("force_exit", detail.exitReason)
        assertEquals(0.1, detail.feeOpenCost)
        assertEquals(listOf("a", "b"), detail.orders.map { it.orderId })
        assertFalse(detail.orders.any { it.isOpen })
        assertFalse(detail.hasOpenOrders)
    }

    @Test
    fun notCached() = runTest {
        assertNull(GetCachedTradeDetailUseCase(FakeTradeLocal())(1, 13))
    }
}
