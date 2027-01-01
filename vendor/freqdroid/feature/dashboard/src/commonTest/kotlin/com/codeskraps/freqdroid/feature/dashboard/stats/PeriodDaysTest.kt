package com.codeskraps.freqdroid.feature.dashboard.stats

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeriodDaysTest {
    private val now = tradeTimeMs("2026-12-22 12:00:00")!!
    private val days = PeriodDays.of(
        listOf(
            closedTrade(1, 1, openDate = "2026-11-22 08:00:00", closeDate = "2026-11-22 18:00:00"),
            closedTrade(1, 2, openDate = "2026-12-10 08:00:00", closeDate = "2026-12-10 18:00:00"),
        ),
        now
    )

    @Test
    fun allCantBeCompared() {
        assertEquals("All has no period before it.", days.cannotCompare(StatsPeriod.All, now))
    }

    @Test
    fun aStretchBeforeIsCheckedToTheMinuteNotTheDay() {
        // 1M from Nov 22 12:00: the month before ends then, before the first trade closed that evening.
        assertEquals(
            "No trades closed in the 30 days before it.",
            days.cannotCompare(StatsPeriod.Last(StatsPeriod.Preset.MONTH), now)
        )
    }

    @Test
    fun aStretchWithATradeBeforeCanBeCompared() {
        val from = tradeTimeMs("2026-12-01 00:00:00")!!
        assertNull(days.cannotCompare(StatsPeriod.Between(from, null), now))
    }
}
