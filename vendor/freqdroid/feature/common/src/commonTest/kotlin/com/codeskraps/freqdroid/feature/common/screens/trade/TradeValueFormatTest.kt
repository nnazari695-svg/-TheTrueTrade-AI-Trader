package com.codeskraps.freqdroid.feature.common.screens.trade

import kotlin.test.Test
import kotlin.test.assertEquals

class TradeValueFormatTest {

    @Test
    fun pricePercentRoundsInsteadOfShowingFloatNoise() {
        // The Trade screen's −2% on 72.35 (72.35 × 0.98 is 70.90299999… as a Double).
        assertEquals("70.903", fmtValue(72.35 * (1.0 + -2 / 100.0)))
        assertEquals("0.922474", fmtValue(0.9413 * 0.98))
    }

    @Test
    fun amountsKeepUpToEightDecimalsTrimmed() {
        assertEquals("1.356", fmtAmount(1.356))
        assertEquals("0.339", fmtAmount(1.356 * 25 / 100.0))
        assertEquals("0.00000001", fmtAmount(0.00000001))
        assertEquals("0", fmtAmount(0.0))
    }

    @Test
    fun aShareOfTheAmountKeepsTheAmountsDecimals() {
        assertEquals("1.071", fmtShareOf(1.356 * 0.79, 1.356))
        assertEquals("0.339", fmtShareOf(1.356 * 0.25, 1.356))
        assertEquals("33", fmtShareOf(100.0 / 3, 100.0))
        assertEquals("0.00012346", fmtShareOf(0.000123456789, 0.000123456789))
    }

    @Test
    fun estimatedValueHasTwoDecimals() {
        assertEquals("98.09", fmtDecimal(98.0904, 2))
    }
}
