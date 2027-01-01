package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class YAxisLabelsTest {

    private fun ticks(min: Double, max: Double) = List(6) { min + (max - min) * it / 5 }

    @Test
    fun shortWhenEveryTickReadsDifferently() {
        assertEquals(listOf("0.0", "2.0k", "4.0k", "6.0k", "8.0k", "10k"), formatYLabels(ticks(0.0, 10_000.0)))
        assertEquals("1.0k", formatYLabels(ticks(1_000.0, 2_000.0))[0])
    }

    @Test
    fun aNarrowRangeAroundAThousandIsWrittenInFull() {
        // A bot's Equity: 962 to 1,172.
        assertEquals(listOf("962", "1004", "1046", "1088", "1130", "1172"), formatYLabels(ticks(962.0, 1172.0)))
    }

    @Test
    fun smallStepsGetDecimals() {
        val labels = formatYLabels(ticks(1000.0, 1000.5))
        assertEquals(6, labels.distinct().size)
        assertEquals("1000.1", labels[1])
    }
}
