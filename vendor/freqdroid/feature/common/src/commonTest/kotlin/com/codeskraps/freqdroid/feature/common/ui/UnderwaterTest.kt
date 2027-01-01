package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.common.util.weekdayOf
import kotlin.test.Test
import kotlin.test.assertEquals

class UnderwaterTest {

    @Test
    fun eachPointIsAgainstTheHighestBalanceSoFar() {
        val balances = listOf(100.0, 90.0, 100.0, 200.0, 150.0, 210.0)
        val points = balances.mapIndexed { i, v -> WalletChartPoint(i.toLong(), v) }
        assertEquals(listOf(0.0, -10.0, 0.0, 0.0, -25.0, 0.0), underwater(points).map { it.totalQuote })
        assertEquals(points.map { it.timestampMs }, underwater(points).map { it.timestampMs })
    }

    @Test
    fun anEmptyBalanceIsNotBelowAPeak() {
        assertEquals(listOf(0.0, 0.0), underwater(List(2) { WalletChartPoint(it.toLong(), 0.0) }).map { it.totalQuote })
    }

    @Test
    fun mondayIsTheFirstWeekday() {
        assertEquals(0, weekdayOf(DateParts(2026, 12, 14)))
        assertEquals(6, weekdayOf(DateParts(2026, 3, 1)))
        assertEquals(3, weekdayOf(DateParts(1970, 1, 1)))
    }
}
