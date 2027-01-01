package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class SignedMoneyTest {
    @Test
    fun twoDecimalsWithASign() {
        assertEquals("+18.06", fmtSignedMoney(18.0604, "USDT"))
        assertEquals("-1204.50", fmtSignedMoney(-1204.5, "USDT"))
        assertEquals("-0.65", fmtSignedMoney(-0.6454, "USDT"))
        assertEquals("0.00", fmtSignedMoney(0.001, "USDT"))
        assertEquals("0.00", fmtSignedMoney(-0.001, "USDC"))
        assertEquals("+0.43", fmtSignedMoney(0.4312, ""))
    }

    @Test
    fun aSmallCoinAmountStillShows() {
        assertEquals("-0.00042", fmtSignedMoney(-0.00042, "BTC"))
        assertEquals("+1.50", fmtSignedMoney(1.5, "BTC"))
        assertEquals("0.00", fmtSignedMoney(0.0, "BTC"))
    }

    @Test
    fun aPairsProfitIsInItsQuote() {
        assertEquals("USDT", quoteCurrency("BTC/USDT"))
        assertEquals("USDT", quoteCurrency("BTC/USDT:USDT"))
        assertEquals("", quoteCurrency("BNB.*"))
    }
}
