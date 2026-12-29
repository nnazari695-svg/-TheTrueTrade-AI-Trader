package com.thetruetrade.scalper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TradingMathTest {
    @Test
    fun flatMarketRsiIsNeutral() {
        assertEquals(50.0, rsi(List(15) { 100.0 }), 0.000001)
    }

    @Test
    fun risingMarketRsiIsOneHundred() {
        assertEquals(100.0, rsi((0..14).map { 100.0 + it }), 0.000001)
    }

    @Test
    fun fallingMarketRsiIsZero() {
        assertEquals(0.0, rsi((0..14).map { 100.0 - it }), 0.000001)
    }

    @Test
    fun quantityRespectsConfiguredRisk() {
        val quantity = calculateDemoQuantity(
            balanceUsdt = 1000.0,
            riskPercent = 1.0,
            entry = 100.0,
            stop = 90.0,
            quoteToUsdt = 1.0
        )
        assertEquals(1.0, quantity, 0.000001)
    }

    @Test
    fun quantityNeverExceedsOneTimesEquityExposure() {
        val quantity = calculateDemoQuantity(
            balanceUsdt = 1000.0,
            riskPercent = 3.0,
            entry = 100.0,
            stop = 99.9,
            quoteToUsdt = 1.0
        )
        assertEquals(10.0, quantity, 0.000001)
        assertTrue(quantity * 100.0 <= 1000.0)
    }

    @Test
    fun invalidConversionPreventsTradeSizing() {
        assertEquals(0.0, calculateDemoQuantity(1000.0, 1.0, 100.0, 90.0, 0.0), 0.0)
    }
}
