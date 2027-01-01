package com.codeskraps.freqdroid.feature.dashboard.timing

import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TradeTimingTest {

    private fun closed(id: Int, openDate: String, profitAbs: Double, closeDate: String? = openDate) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = openDate, closeDate = closeDate, openRate = 1.0, closeRate = 1.0,
        profitAbs = profitAbs, profitRatio = profitAbs / 100.0, isOpen = false, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    private val utc: (Long) -> Long = { it }

    @Test
    fun groupsByHourAndWeekdayInUtc() {
        // 2026-12-07 is a Monday, 2026-12-13 a Sunday.
        val t = tradeTiming(
            listOf(
                closed(1, "2026-12-07 14:05:00", 2.0),
                closed(2, "2026-12-07 14:59:59", -1.0),
                closed(3, "2026-12-13 00:00:00", 0.0),
            ),
            utc
        )
        assertEquals(TimingBucket(2, 1, 1.0, 0.01), t.byHour[14])
        assertEquals(TimingBucket(1, 1, 0.0), t.byHour[0])
        assertEquals(TimingBucket(2, 1, 1.0, 0.01), t.byWeekday[0])
        assertEquals(TimingBucket(1, 1, 0.0), t.byWeekday[6])
        assertEquals(3, t.byHour.sumOf { it.count })
    }

    @Test
    fun theDisplayZoneCanMoveATradeToTheNextDay() {
        // Sunday 23:30 UTC is Monday 01:30 at UTC+2.
        val t = tradeTiming(listOf(closed(1, "2026-12-13 23:30:00", 1.0)), { it + 2 * 3_600_000L })
        assertEquals(1, t.byHour[1].count)
        assertEquals(1, t.byWeekday[0].count)
    }

    @Test
    fun theAverageCountsEachTradesPercentageAlike() {
        // +2 % on a stake of 1,000 and -1 % on one of 10: +19.9 in all, +0.5 % on average.
        val t = tradeTiming(
            listOf(
                closed(1, "2026-12-07 14:00:00", 20.0).copy(stakeAmount = 1_000.0, profitRatio = 0.02),
                closed(2, "2026-12-07 14:30:00", -0.1).copy(stakeAmount = 10.0, profitRatio = -0.01),
            ),
            utc
        )
        assertEquals(19.9, t.byHour[14].value(TimingMode.TOTAL), 1e-9)
        assertEquals(0.5, t.byHour[14].value(TimingMode.AVERAGE), 1e-9)
        assertEquals(0.0, t.byHour[15].value(TimingMode.AVERAGE))
    }

    @Test
    fun onlyAnAverageOfFewTradesIsFaint() {
        assertTrue(TimingBucket(count = 4).isFaint(TimingMode.AVERAGE))
        assertFalse(TimingBucket(count = 5).isFaint(TimingMode.AVERAGE))
        assertFalse(TimingBucket(count = 0).isFaint(TimingMode.AVERAGE))
        assertFalse(TimingBucket(count = 4).isFaint(TimingMode.TOTAL))
    }

    @Test
    fun winRate() {
        assertEquals(50.0, TimingBucket(4, 2, 0.0).winRatePct)
        assertEquals(0.0, TimingBucket().winRatePct)
    }

    @Test
    fun unparsableDatesAreLeftOut() {
        assertEquals(0, tradeTiming(listOf(closed(1, "", 1.0)), utc).byHour.sumOf { it.count })
    }

    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

    @Test
    fun heldBucketsFollowTheTrades() {
        val open = "2026-12-07 00:00:00"
        // Two trades each at 3m, 20m, 50m, 3h, 10h and 2d.
        val closes = listOf(
            "2026-12-07 00:03:00", "2026-12-07 00:20:00", "2026-12-07 00:50:00",
            "2026-12-07 03:00:00", "2026-12-07 10:00:00", "2026-12-09 00:00:00",
        )
        val trades = closes.flatMapIndexed { i, c -> listOf(closed(2 * i, open, 1.0, c), closed(2 * i + 1, open, -1.0, c)) } +
            closed(99, open, 1.0, null) // no close date: left out of byHeld
        val t = tradeTiming(trades, utc)
        // Quantile edges 20m, 50m, 3h, 10h, 2d snap to 15m, 1h, 4h, 12h, 2d; 12h–2d would be
        // empty, so it merges into the last bucket.
        assertEquals(listOf("<15m", "15m–1h", "1–4h", "4–12h", "≥12h"), t.heldLabels)
        assertEquals(listOf(2, 4, 2, 2, 2), t.byHeld.map { it.count })
        assertEquals(TimingBucket(2, 1, 0.0), t.byHeld[4])
        assertEquals(13, t.byHour.sumOf { it.count })
    }

    @Test
    fun aScalperGetsMinuteBuckets() {
        val held = listOf(1, 2, 3, 4, 6, 8, 12, 16, 25, 40).map { it * min }
        val edges = heldEdges(held)
        assertEquals(true, edges.all { it < hour })
        assertEquals(true, edges.size >= 3)
    }

    @Test
    fun edgesSitBetweenTheShortestAndLongest() {
        // All held the same time: one bucket.
        assertEquals(emptyList(), heldEdges(listOf(hour, hour, hour)))
        // 55m alone below 1h, the rest from 1h.
        assertEquals(listOf(hour), heldEdges(listOf(55 * min, hour, 65 * min)))
        assertEquals(listOf("All"), heldLabels(emptyList()))
        assertEquals(emptyList(), heldEdges(listOf(3 * day)))
    }

    @Test
    fun aBucketIncludesItsLowerEdge() {
        val open = "2026-12-07 00:00:00"
        // Edges 1h and 1d: exactly 1h goes up to 1h–1d, exactly 1d to ≥1d.
        val trades = listOf(
            closed(1, open, 1.0, "2026-12-07 00:30:00"),
            closed(2, open, 1.0, "2026-12-07 01:00:00"),
            closed(3, open, 1.0, "2026-12-08 00:00:00"),
        )
        assertEquals(listOf(hour, day), heldEdges(listOf(30 * min, hour, day), buckets = 3))
        val t = tradeTiming(trades, utc)
        assertEquals(listOf("<1h", "1h–1d", "≥1d"), t.heldLabels)
        assertEquals(listOf(1, 1, 1), t.byHeld.map { it.count })
    }

    @Test
    fun noBucketIsLeftEmpty() {
        val held = listOf(2 * min, 2 * min, 3 * day, 3 * day, 3 * day, 3 * day)
        val edges = heldEdges(held)
        val counts = List(edges.size + 1) { b ->
            held.count { h -> (b == 0 || h >= edges[b - 1]) && (b == edges.size || h < edges[b]) }
        }
        assertEquals(true, counts.all { it > 0 }, "edges $edges, counts $counts")
    }

    @Test
    fun durationLabels() {
        assertEquals("5m", fmtDuration(5 * min))
        assertEquals("2h", fmtDuration(2 * hour))
        assertEquals("3d", fmtDuration(3 * day))
        assertEquals("1w", fmtDuration(7 * day))
        assertEquals(listOf("<1h", "1h–1d", "≥1d"), heldLabels(listOf(hour, day)))
    }
}
