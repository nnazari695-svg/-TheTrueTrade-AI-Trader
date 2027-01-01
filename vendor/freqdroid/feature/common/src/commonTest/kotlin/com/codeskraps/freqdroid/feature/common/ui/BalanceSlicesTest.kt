package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BalanceSlicesTest {

    private val amber = Color(0xFFFFAB40)

    private fun c(currency: String, est: Double) =
        CurrencyBalance(currency = currency, available = 0.0, estStake = est, stake = "USDT", isPosition = false)

    private fun List<BalanceSlice>.names() = map { it.currency?.currency ?: "orders" }

    @Test
    fun stakeCurrencyComesFirstInItsColourWhateverTheOrder() {
        val a = balanceSlices(listOf(c("SOL", 50.0), c("USDT", 800.0), c("XRP", 60.0)), "USDT")
        val b = balanceSlices(listOf(c("XRP", 600.0), c("SOL", 900.0), c("USDT", 10.0)), "USDT")
        for (slices in listOf(a, b)) {
            assertEquals("USDT", slices.first().currency?.currency)
            assertEquals(StakeSliceColor, slices.first().color)
            assertTrue(slices.drop(1).none { it.color == StakeSliceColor })
        }
    }

    @Test
    fun theRestLargestFirst() {
        val slices = balanceSlices(listOf(c("SOL", 50.0), c("USDT", 800.0), c("XRP", 60.0), c("BTC", 70.0)), "USDT")
        assertEquals(listOf("USDT", "BTC", "XRP", "SOL"), slices.names())
    }

    @Test
    fun noStakeCurrencyHeldOrKnown() {
        val slices = balanceSlices(listOf(c("SOL", 50.0), c("XRP", 60.0)), "")
        assertEquals(listOf("XRP", "SOL"), slices.names())
        assertTrue(slices.none { it.color == StakeSliceColor })
    }

    @Test
    fun openOrdersComeLastTakenOutOfTheStakeCurrency() {
        val slices = balanceSlices(listOf(c("SOL", 50.0), c("USDT", 800.0), c("XRP", 60.0)), "USDT", inOpenOrders = 300.0, openOrdersColor = amber)
        assertEquals(listOf("USDT", "XRP", "SOL", "orders"), slices.names())
        assertEquals(500.0, slices.first().amount)
        assertEquals(300.0, slices.last().amount)
        assertEquals(amber, slices.last().color)
        assertTrue(slices.last().isOpenOrders)
        assertEquals(910.0, slices.sumOf { it.amount }) // still the total
    }

    @Test
    fun openOrdersNeverMoreThanTheStakeCurrencyHolds() {
        val slices = balanceSlices(listOf(c("USDT", 100.0), c("SOL", 50.0)), "USDT", inOpenOrders = 250.0)
        assertEquals(0.0, slices.first().amount)
        assertEquals(100.0, slices.last().amount)
        assertEquals(150.0, slices.sumOf { it.amount })
    }

    @Test
    fun noOpenOrdersSliceWithoutOrdersOrAStakeCurrency() {
        assertTrue(balanceSlices(listOf(c("USDT", 100.0)), "USDT", inOpenOrders = 0.0).none { it.isOpenOrders })
        assertTrue(balanceSlices(listOf(c("SOL", 100.0)), "USDT", inOpenOrders = 40.0).none { it.isOpenOrders })
    }

    @Test
    fun noOtherSliceIsTheOpenOrdersOrange() {
        val slices = balanceSlices(List(12) { c("C$it", 10.0 + it) } + c("USDT", 5.0), "USDT")
        assertTrue(slices.none { it.color == Color(0xFFFFB74D) })
    }
}
