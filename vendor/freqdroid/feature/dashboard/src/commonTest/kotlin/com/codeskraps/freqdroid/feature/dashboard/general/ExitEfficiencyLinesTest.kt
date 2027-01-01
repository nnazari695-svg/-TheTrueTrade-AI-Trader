package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.ExitEfficiency
import kotlin.test.Test
import kotlin.test.assertEquals

class ExitEfficiencyLinesTest {

    @Test
    fun bothLines() {
        assertEquals(
            listOf("Winners kept" to "61.70% of their best move", "Winners dipped / Losers ran" to "-1.80% / +0.90%"),
            exitEfficiencyLines(ExitEfficiency(61.7, -1.8, 0.9, 10))
        )
    }

    @Test
    fun onlyLosers() {
        assertEquals(
            listOf("Winners dipped / Losers ran" to "– / +2.50%"),
            exitEfficiencyLines(ExitEfficiency(null, null, 2.5, 3))
        )
    }
}
