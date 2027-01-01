package com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit

import com.codeskraps.freqdroid.feature.common.ui.CumulativePoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CumulativeProfitStateTest {

    private val points = listOf(
        CumulativePoint(1_000L, 1.0),
        CumulativePoint(2_000L, -2.0),
        CumulativePoint(3_000L, 3.0)
    )

    private fun state(windowStart: Int, windowEnd: Int, projection: Double? = 2.5) = CumulativeProfitState(
        points = points,
        openProjection = projection,
        windowStart = windowStart,
        windowEnd = windowEnd,
        isLoading = false
    )

    @Test
    fun projectionShowsWhileTheWindowReachesTheLatestTrade() {
        assertEquals(2.5, state(0, 2).visibleOpenProjection)
        assertEquals(2.5, state(1, 2).visibleOpenProjection)
    }

    @Test
    fun projectionHiddenWhenTheWindowEndsEarlier() {
        assertNull(state(0, 1).visibleOpenProjection)
        assertNull(state(0, 0).visibleOpenProjection)
    }

    @Test
    fun noProjectionWithoutOpenTradesOrPoints() {
        assertNull(state(0, 2, projection = null).visibleOpenProjection)
        assertNull(CumulativeProfitState(openProjection = 2.5).visibleOpenProjection)
    }
}
