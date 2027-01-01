package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CumulativeTimelineTest {

    private fun ms(date: String) = parseDateToEpochMs(date)!!

    private fun closed(id: Int, profit: Double, open: String, close: String?) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = open, closeDate = close, openRate = 1.0, closeRate = 1.0,
        profitAbs = profit, profitRatio = profit / 100.0, isOpen = false, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    @Test
    fun pointsRunByCloseFromTheFirstOpenWithWhenEachOpened() {
        val points = cumulativePointsOf(
            listOf(
                closed(2, -1.0, "2026-12-10 00:00:00", "2026-12-12 00:00:00"),
                closed(1, 2.0, "2026-12-01 00:00:00", "2026-12-02 00:00:00"),
                closed(3, 5.0, "2026-12-11 00:00:00", null),
            )
        )
        assertEquals(listOf(0.0, 2.0, 1.0), points.map { it.cumProfit })
        assertEquals(
            listOf("2026-12-01 00:00:00", "2026-12-02 00:00:00", "2026-12-12 00:00:00").map(::ms),
            points.map { it.timestampMs }
        )
        assertEquals(listOf(null, ms("2026-12-01 00:00:00"), ms("2026-12-10 00:00:00")), points.map { it.openedMs })
    }

    @Test
    fun noClosedTradeNoPoints() {
        assertEquals(emptyList(), cumulativePointsOf(emptyList()))
        assertNull(cumulativeSpan(emptyList(), withProjection = true))
    }

    @Test
    fun theSpanRunsToNowOnlyWithTheProjection() {
        val points = listOf(CumulativePoint(1_000L, 0.0), CumulativePoint(5_000L, 1.0))
        assertEquals(1_000L..5_000L, cumulativeSpan(points, withProjection = false, nowMs = 9_000L))
        assertEquals(1_000L..9_000L, cumulativeSpan(points, withProjection = true, nowMs = 9_000L))
        // A clock behind the last close doesn't cut it off.
        assertEquals(1_000L..5_000L, cumulativeSpan(points, withProjection = true, nowMs = 2_000L))
    }

    @Test
    fun theScalePlacesMomentsByTime() {
        val scale = TimeScale(0L..100L, left = 10f, width = 200f)
        assertEquals(10f, scale.x(0L))
        assertEquals(60f, scale.x(25L))
        assertEquals(210f, scale.x(100L))
        assertEquals(210f, scale.x(500L))
        // One moment: the middle.
        assertEquals(110f, TimeScale(7L..7L, left = 10f, width = 200f).x(7L))
    }
}
