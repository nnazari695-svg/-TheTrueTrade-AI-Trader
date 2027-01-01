package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class PerformanceDtoTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private fun near(expected: Double, actual: Double) =
        assertEquals(expected, actual, absoluteTolerance = 1e-9)

    @Test
    fun mixTagsUseProfitRatioNotTheBrokenPct() {
        // Pre-291ba9b bots sent an aggregated profit_pct that didn't match profit_ratio.
        val rows = json.decodeFromString(
            ListSerializer(MixTagStatsDto.serializer()),
            """[{"mix_tag": "rsi_cross roi", "profit_ratio": 0.0123, "profit_pct": 4.56,
                 "profit_abs": 12.3, "count": 4}]"""
        )
        near(1.23, rows.single().profitPercent)
        assertEquals(12.3, rows.single().profitAbs)
    }

    @Test
    fun performanceEntriesAndExitsConvertRatioToPercent() {
        val perf = json.decodeFromString(
            ListSerializer(PerformanceEntryDto.serializer()),
            """[{"pair": "BTC/USDT", "profit": 2.5, "profit_ratio": 0.025, "profit_pct": 2.5,
                 "profit_abs": 5.0, "count": 2}]"""
        ).single()
        near(2.5, perf.profitPercent)

        val entry = json.decodeFromString(
            EntryStatsDto.serializer(),
            """{"enter_tag": "long_dip", "profit_ratio": -0.004, "profit_pct": -0.4, "profit_abs": -1.0, "count": 1}"""
        )
        near(-0.4, entry.profitPercent)

        val exit = json.decodeFromString(
            ExitStatsDto.serializer(),
            """{"exit_reason": "roi", "profit_ratio": 0.1, "profit_pct": 10.0, "profit_abs": 20.0, "count": 3}"""
        )
        near(10.0, exit.profitPercent)
    }

    @Test
    fun fallsBackToPctWithoutRatio() {
        val entry = json.decodeFromString(
            EntryStatsDto.serializer(),
            """{"enter_tag": "x", "profit_ratio": null, "profit_pct": 3.3, "profit_abs": 1.0, "count": 1}"""
        )
        near(3.3, entry.profitPercent)
    }
}
