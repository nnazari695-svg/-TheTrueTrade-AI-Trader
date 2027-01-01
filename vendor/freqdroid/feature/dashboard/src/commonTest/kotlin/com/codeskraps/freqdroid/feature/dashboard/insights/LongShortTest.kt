package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class LongShortTest : StatsTestBase() {

    @Test
    fun eachSideHasItsOwnFigures() {
        val sides = longShort(
            listOf(
                closedTrade(1, 1, profitAbs = 6.0, openDate = "2026-10-01 00:00:00", closeDate = "2026-10-01 02:00:00"),
                closedTrade(1, 2, profitAbs = -2.0, openDate = "2026-10-01 00:00:00", closeDate = "2026-10-01 04:00:00"),
                closedTrade(1, 3, profitAbs = 5.0, isShort = true).copy(pair = "ETH/USDT"),
            )
        )
        with(sides.long) {
            assertEquals(2, count)
            assertEquals(4.0, profit)
            assertEquals(50.0, winRatePct)
            assertEquals(2.0, avgProfitPct!!, 1e-9)
            assertEquals(3.0, profitFactor)
            assertEquals(3 * 3_600_000L, avgHeldMs)
            assertEquals(1 to 2, best?.tradeId to worst?.tradeId)
        }
        assertEquals(1, sides.short.count)
        // Nothing lost: no factor, rather than an endless one.
        assertNull(sides.short.profitFactor)
        assertEquals(listOf(PairSides("ETH/USDT", null, 5.0), PairSides("BTC/USDT", 4.0, null)), sides.pairs)
    }

    @Test
    fun bestAndWorstGoByAmountNotPercentage() {
        val side = sideStats(
            listOf(
                closedTrade(1, 1, profitAbs = 20.0, profitRatio = 0.01),
                closedTrade(1, 2, profitAbs = 5.0, profitRatio = 0.05),
                closedTrade(1, 3, profitAbs = -9.0, profitRatio = -0.01),
                closedTrade(1, 4, profitAbs = -3.0, profitRatio = -0.04),
            )
        )
        assertEquals(1 to 3, side.best?.tradeId to side.worst?.tradeId)
    }

    @Test
    fun aSideWithoutTradesSaysNothing() {
        val sides = longShort(listOf(closedTrade(1, 1)))
        assertEquals(SideStats(0, 0, 0.0, null, null, null, null, null), sides.short)
        assertNull(sides.short.winRatePct)
        assertEquals(emptyList(), sides.shortLine)
    }

    @Test
    fun bothLinesCoverTheSameTimeInCloseOrder() {
        val sides = longShort(
            listOf(
                closedTrade(1, 3, profitAbs = -1.0, closeDate = "2026-10-04 00:00:00"),
                closedTrade(1, 1, profitAbs = 3.0, closeDate = "2026-10-02 00:00:00"),
                closedTrade(1, 2, profitAbs = 7.0, closeDate = "2026-10-03 00:00:00", isShort = true),
            )
        )
        assertEquals(listOf(0.0, 3.0, 2.0, 2.0), sides.longLine.map { it.totalQuote })
        assertEquals(listOf(0.0, 7.0, 7.0), sides.shortLine.map { it.totalQuote })
        assertEquals(sides.longLine.first().timestampMs, sides.shortLine.first().timestampMs)
        assertEquals(sides.longLine.last().timestampMs, sides.shortLine.last().timestampMs)
    }

    @Test
    fun knownOnceABotInViewHasAnswered() = statsTest(bot(1), bot(2)) { rig ->
        rig.generals[1] = BotGeneralInfoSnapshot(shortAllowed = false)
        rig.generals[2] = BotGeneralInfoSnapshot(shortAllowed = true)
        val model = CanShortViewModel(rig.botSource, rig.cache, rig.trades, rig.engine)
        runCurrent()
        assertNull(model.state.value)
        model.startAutoSync()
        runCurrent()
        assertEquals(true, model.state.value)

        model.setScope(1)
        runCurrent()
        assertEquals(false, model.state.value)

        // Closed shorts from before it was switched to spot still count.
        rig.trades.trades.value = listOf(closedTrade(1, 1, isShort = true))
        runCurrent()
        assertEquals(true, model.state.value)
        model.stopAutoSync()
    }
}
