package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals

class CurrencyTotalsTest {

    private data class Row(val currency: String, val amount: Double)

    private fun totals(vararg rows: Row) = totalsByCurrency(rows.asList(), { it.currency }, { it.amount })

    @Test
    fun singleCurrencyGivesOneTotal() {
        assertEquals(
            listOf(CurrencyAmount("USDT", 15.0)),
            totals(Row("USDT", 10.0), Row("USDT", 5.0)),
        )
    }

    @Test
    fun mixedCurrenciesAreNeverSummed() {
        assertEquals(
            listOf(CurrencyAmount("USDT", 12.0), CurrencyAmount("BTC", 0.003)),
            totals(Row("USDT", 10.0), Row("BTC", 0.001), Row("USDT", 2.0), Row("BTC", 0.002)),
        )
    }

    @Test
    fun blankCurrencyJoinsTheOnlyKnownOne() {
        // A bot whose config hasn't loaded yet shouldn't split a single-currency total.
        assertEquals(listOf(CurrencyAmount("USDT", 10.0)), totals(Row("", 0.0), Row("USDT", 10.0)))
    }

    @Test
    fun blankCurrencyStaysApartWhenSeveralAreKnown() {
        assertEquals(
            listOf(CurrencyAmount("USDT", 1.0), CurrencyAmount("", 2.0), CurrencyAmount("BTC", 3.0)),
            totals(Row("USDT", 1.0), Row("", 2.0), Row("BTC", 3.0)),
        )
    }

    @Test
    fun formatting() {
        assertEquals("12.50 USDT", listOf(CurrencyAmount("USDT", 12.5)).formatTotals())
        assertEquals(
            "12.50 USDT · 0.25 BTC",
            listOf(CurrencyAmount("USDT", 12.5), CurrencyAmount("BTC", 0.25)).formatTotals(),
        )
        assertEquals("0.00", emptyList<CurrencyAmount>().formatTotals())
    }
}
