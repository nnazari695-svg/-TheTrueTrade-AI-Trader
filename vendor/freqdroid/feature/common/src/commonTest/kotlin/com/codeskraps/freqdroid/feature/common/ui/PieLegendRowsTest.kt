package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class PieLegendRowsTest {

    // bodySmall at font scale 1: 16dp rows, 6dp apart, in the Bot screen's 220dp pie.
    private fun rows(available: Float, legend: Int, openOrders: Int, row: Float = 16f) =
        pieLegendRows(available, rowHeight = row, moreHeight = row, spacing = 6f, legend = legend, openOrders = openOrders)

    @Test
    fun fewCurrenciesAllShown() {
        assertEquals(3, rows(220f, legend = 3, openOrders = 1))
    }

    @Test
    fun manyCurrenciesCappedWithMoreAndOpenOrders() {
        // 7 + "+N more" + Open orders = 9 lines = 9 * 16 + 8 * 6 = 192dp.
        assertEquals(7, rows(220f, legend = 20, openOrders = 1))
    }

    @Test
    fun largeFontKeepsOpenOrdersAndMoreInside() {
        // Rows of 24dp: n + 2 lines must fit 220dp → 7 lines (7 * 24 + 6 * 6 = 204) → 5 currencies.
        assertEquals(5, rows(220f, legend = 20, openOrders = 1, row = 24f))
    }

    @Test
    fun allCurrenciesFitWithoutMoreButNotWithIt() {
        // 8 lines of 24dp without "+N more" = 8 * 24 + 7 * 6 = 234 > 220, so 5 and "+2 more".
        assertEquals(5, rows(220f, legend = 7, openOrders = 1, row = 24f))
        // Exactly 7 currencies and no open orders: 7 * 24 + 6 * 6 = 204, all shown.
        assertEquals(7, rows(220f, legend = 7, openOrders = 0, row = 24f))
    }

    @Test
    fun nothingFitsShowsNoCurrencies() {
        assertEquals(0, rows(30f, legend = 5, openOrders = 1))
    }
}
