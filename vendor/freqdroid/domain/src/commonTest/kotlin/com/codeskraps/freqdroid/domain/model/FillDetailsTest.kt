package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FillDetailsTest {

    private fun fill(id: String, side: String, amount: Double, price: Double, ts: Long, isShort: Boolean = false) =
        Fill(1, 7, "BTC/USDT", isShort, id, side, amount, price, ts, null)

    private fun trade(
        isOpen: Boolean,
        profitAbs: Double = 0.0,
        profitRatio: Double = 0.0,
        isShort: Boolean = false,
        leverage: Double = 1.0,
        fee: Double? = 0.001
    ) = Trade(
        botId = 1, tradeId = 7, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = "2026-12-12 09:14:00", closeDate = null, openRate = 100.0, closeRate = null,
        profitAbs = profitAbs, profitRatio = profitRatio, isOpen = isOpen, leverage = leverage,
        isShort = isShort, enterTag = null, exitReason = null, feeOpenRate = fee, feeCloseRate = fee
    )

    private fun Map<FillKey, FillDetails>.of(id: String) = assertNotNull(get(FillKey(1, 7, id)))

    private val ladder = listOf(
        fill("a", "buy", 0.01, 97000.0, 1),
        fill("b", "buy", 0.01, 95000.0, 2),
        fill("c", "sell", 0.01, 98000.0, 3)
    )
    private val closedLadder = ladder + fill("d", "sell", 0.01, 99000.0, 4)

    @Test
    fun labelsFollowTheOrderTheyFilledIn() {
        val details = closedLadder.reversed().fillDetails(listOf(trade(isOpen = false, profitAbs = 46.11)))
        assertEquals(
            listOf(OrderKind.ENTRY, OrderKind.ADD, OrderKind.TRIM, OrderKind.EXIT),
            listOf("a", "b", "c", "d").map { details.of(it).kind }
        )
        assertNull(details.of("a").profitAbs)
        assertNull(details.of("b").profitAbs)
    }

    @Test
    fun anOpenTradesTrimPaysItsFees() {
        val trim = ladder.fillDetails(listOf(trade(isOpen = true))).of("c")
        assertEquals(OrderKind.TRIM, trim.kind)
        // Average 96,000: 20 made, 0.96 + 0.98 of fees.
        assertEquals(18.06, assertNotNull(trim.profitAbs), 1e-6)
        assertEquals(18.06 / 960.0, assertNotNull(trim.profitRatio), 1e-9)
    }

    @Test
    fun aClosedTradesExitsAddUpToItsProfit() {
        val details = closedLadder.fillDetails(listOf(trade(isOpen = false, profitAbs = 46.11)))
        val trim = assertNotNull(details.of("c").profitAbs)
        val exit = assertNotNull(details.of("d").profitAbs)
        assertEquals(46.11, trim + exit, 1e-9)
        assertEquals(18.06, trim, 0.01)
    }

    @Test
    fun aSingleExitHasTheTradesOwnProfit() {
        val fills = listOf(fill("a", "buy", 1.0, 100.0, 1), fill("b", "sell", 0.999, 110.0, 2))
        val exit = fills.fillDetails(listOf(trade(isOpen = false, profitAbs = 9.7, profitRatio = 0.0969))).of("b")
        assertEquals(FillDetails(OrderKind.EXIT, 9.7, 0.0969), exit)
    }

    @Test
    fun aShortProfitsFromAFallAndLeverageCounts() {
        val fills = listOf(
            fill("a", "sell", 2.0, 100.0, 1, isShort = true),
            fill("b", "buy", 1.0, 90.0, 2, isShort = true)
        )
        val trim = fills.fillDetails(listOf(trade(isOpen = true, isShort = true, leverage = 3.0, fee = 0.0))).of("b")
        assertEquals(10.0, assertNotNull(trim.profitAbs), 1e-9)
        assertEquals(0.3, assertNotNull(trim.profitRatio), 1e-9)
    }

    @Test
    fun addingAfterATrimMovesTheAverageFromWhatWasLeft() {
        val fills = listOf(
            fill("a", "buy", 2.0, 100.0, 1),
            fill("b", "sell", 1.0, 110.0, 2),
            fill("c", "buy", 1.0, 80.0, 3),
            fill("d", "sell", 1.0, 100.0, 4)
        )
        val details = fills.fillDetails(listOf(trade(isOpen = true, fee = 0.0)))
        assertEquals(10.0, assertNotNull(details.of("b").profitAbs), 1e-9)
        assertEquals(OrderKind.ADD, details.of("c").kind)
        assertEquals(10.0, assertNotNull(details.of("d").profitAbs), 1e-9)
    }

    @Test
    fun noProfitWithoutWhatItTakesToKnowIt() {
        // No trade, no fee rates yet, no entry, or a closed trade with an exit missing.
        assertNull(ladder.fillDetails(emptyList()).of("c").profitAbs)
        assertNull(ladder.fillDetails(listOf(trade(isOpen = true, fee = null))).of("c").profitAbs)
        assertNull(ladder.drop(2).fillDetails(listOf(trade(isOpen = true))).of("c").profitAbs)
        assertNull(ladder.fillDetails(listOf(trade(isOpen = false, profitAbs = 46.0))).of("c").profitAbs)
    }
}
