package com.codeskraps.freqdroid.feature.dashboard.wallethistory

import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import kotlin.test.Test
import kotlin.test.assertEquals

class TotalBalanceTest {
    private fun series(vararg points: Pair<Long, Double>) =
        WalletSeries("bot", Color.Red, points.map { (t, v) -> WalletChartPoint(t, v) })

    @Test
    fun oneBot() = assertEquals(
        listOf(100.0, 110.0),
        totalBalance(listOf(series(1L to 100.0, 2L to 110.0)), listOf(1L, 2L))
    )

    @Test
    fun botsAddUpWithTheirLatestPoint() {
        val a = series(1L to 100.0, 3L to 120.0)
        val b = series(2L to 50.0, 3L to 40.0)
        // At 1 only a has started; at 2, a still at 100 plus b's 50; at 3 both moved.
        assertEquals(listOf(100.0, 150.0, 160.0), totalBalance(listOf(a, b), listOf(1L, 2L, 3L)))
    }

    @Test
    fun noBots() = assertEquals(listOf(0.0), totalBalance(emptyList(), listOf(1L)))
}
