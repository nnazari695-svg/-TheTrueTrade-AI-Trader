package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.ChartType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shapes are LadderFlip's subplots on a live bot, which drew empty before. */
class SubplotLevelsTest {

    private fun flat(v: Double?, n: Int = 5) = List(n) { v }

    @Test
    fun aThresholdIsALevelEvenWhenTheSeriesDoesNotReachIt() {
        // ChartLib keeps the level in range.
        val levels = subplotLevels(
            mapOf("rsi" to ChartType.LINE, "rsi_high" to ChartType.LINE),
            mapOf("rsi" to listOf(35.0, 50.0, 60.0), "rsi_high" to flat(70.0, 3))
        )
        assertEquals(mapOf("rsi_high" to 70.0), levels)
    }

    @Test
    fun flatLinesAloneAreLevels() {
        // "30d median notional $M": two lines, each one value all along.
        val levels = subplotLevels(
            mapOf("vol_med_m" to ChartType.LINE, "vol_floor_m" to ChartType.LINE),
            mapOf("vol_med_m" to flat(4165.5), "vol_floor_m" to flat(0.7))
        )
        assertEquals(mapOf("vol_med_m" to 4165.5, "vol_floor_m" to 0.7), levels)
    }

    @Test
    fun constantBarsStayBars() {
        // "Signals": 0/1 bars, each constant over the candles.
        val levels = subplotLevels(
            mapOf("ladder_ok_next" to ChartType.BAR, "cetp_short" to ChartType.BAR),
            mapOf("ladder_ok_next" to flat(1.0), "cetp_short" to flat(0.0))
        )
        assertTrue(levels.isEmpty())
    }

    @Test
    fun aLineWithGapsOrASecondValueIsNotALevel() {
        // "BTC regime": btc_30d_pct has a value on the older candles only.
        val levels = subplotLevels(
            mapOf(
                "btc_off_pct" to ChartType.LINE,
                "btc_30d_pct" to ChartType.LINE,
                "btc_pct" to ChartType.LINE,
                "lev_new" to ChartType.BAR
            ),
            mapOf(
                "btc_off_pct" to flat(-15.0, 4),
                "btc_30d_pct" to listOf(-33.0, -33.0, null, null),
                "btc_pct" to listOf(-12.0, -14.0, -15.0, -16.0),
                "lev_new" to flat(1.0, 4)
            )
        )
        assertEquals(mapOf("btc_off_pct" to -15.0), levels)
    }

    @Test
    fun aColumnOfNaNIsNotALevel() {
        assertTrue(subplotLevels(mapOf("x" to ChartType.LINE), mapOf("x" to flat(Double.NaN))).isEmpty())
    }
}
