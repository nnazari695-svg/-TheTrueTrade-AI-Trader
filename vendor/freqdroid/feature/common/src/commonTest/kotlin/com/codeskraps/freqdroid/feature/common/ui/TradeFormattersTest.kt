package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class TradeFormattersTest {

    @Test
    fun largeValuesDoNotSaturateAtIntMax() {
        // Int-based rounding used to show every BTC price as 2147.483647.
        assertEquals("97123.456789", fmt6(97_123.456789))
        assertEquals("97123.457", fmtRate(97_123.456789))
        assertEquals("125000000", fmtRate(125_000_000.0))
    }

    @Test
    fun subCentPricesKeepPrecisionWithoutScientificNotation() {
        assertEquals("0.00001234", fmtRate(0.00001234))
        assertEquals("0.00001234", fmt6(0.00001234))
        assertEquals("0.5", fmtRate(0.5))
    }

    @Test
    fun roundsHalfUpAndTrimsTrailingZeros() {
        assertEquals("1.235", formatDecimal(1.2345, 3))
        assertEquals("2", formatDecimal(1.9999, 3))
        assertEquals("100", formatDecimal(100.0, 6))
        assertEquals("0", formatDecimal(0.0, 6))
    }

    @Test
    fun fmt2AndFmt4NeverUseScientificNotation() {
        // The Balance screen showed a 0.00062 BTC holding as "6.0E-4".
        assertEquals("0.0006", fmt4(0.00062))
        assertEquals("0.00", fmt2(0.00062))
        assertEquals("989.99", fmt2(989.99))
        assertEquals("100.00", fmt2(100.0))
        assertEquals("-12.50", fmt2(-12.5))
        assertEquals("0.00062", fmtRate(0.00062))
    }

    @Test
    fun negativeValues() {
        assertEquals("-12.5", fmt6(-12.5))
        assertEquals("-0.00012", fmtRate(-0.00012))
        assertEquals("0", formatDecimal(-0.0000001, 3))
    }

    @Test
    fun fmtDecimalsPadsToFixedDecimals() {
        assertEquals("12.50", 12.5.fmtDecimals(2))
        assertEquals("3.00", 3.0.fmtDecimals(2))
        assertEquals("-0.50", (-0.5).fmtDecimals(2))
        assertEquals("0.00", (-0.001).fmtDecimals(2))
        assertEquals("0.3000", (0.1 + 0.2).fmtDecimals(4))
        assertEquals("1.24", 1.2391.fmtDecimals(2))
    }

    @Test
    fun fmtDecimalsAvoidsScientificNotation() {
        assertEquals("12345678.90", 12_345_678.9.fmtDecimals(2))
    }

    @Test
    fun hugeMagnitudesDropDecimalsInsteadOfOverflowing() {
        assertEquals("12345678901234", formatDecimal(12_345_678_901_234.0, 6))
        assertEquals("NaN", formatDecimal(Double.NaN, 3))
    }

    @Test
    fun signedPercentAlwaysShowsSignAndTwoDecimals() {
        assertEquals("-4.89%", fmtSignedPct(-4.8899))
        assertEquals("+1.20%", fmtSignedPct(1.2))
        assertEquals("0.00%", fmtSignedPct(0.0))
        assertEquals("0.00%", fmtSignedPct(-0.001))
    }

    @Test
    fun percentThenAmount() {
        assertEquals("+2.10% (20.40)", fmtPctMoney(2.1, 20.4, "USDT"))
        assertEquals("-1.10% (-0.00042)", fmtPctMoney(-1.1, -0.00042, "BTC"))
    }
}
