package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import com.codeskraps.freqdroid.feature.dashboard.bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RatioRatingTest {

    @Test
    fun aLimitBelongsToTheBandItStarts() {
        with(RatioScale.PROFIT_FACTOR) {
            assertEquals(RatioRating.LOSING, rate(0.99))
            assertEquals(RatioRating.WEAK, rate(1.0))
            assertEquals(RatioRating.FAIR, rate(1.25))
            assertEquals(RatioRating.GOOD, rate(1.75))
        }
        assertEquals(RatioRating.WEAK, RatioScale.SQN.rate(1.22))
        assertEquals(RatioRating.LOSING, RatioScale.EXPECTANCY_RATIO.rate(-0.02))
    }

    @Test
    fun limitsAreInOrder() {
        RatioScale.entries.forEach { s ->
            val edges = listOf(s.min, s.weak, s.fair, s.good, s.max)
            assertTrue(edges.zipWithNext().all { (a, b) -> a < b }, s.name)
        }
    }

    @Test
    fun theMarkerIsInItsBandAndStaysOnTheBar() {
        with(RatioScale.SHARPE) {
            assertEquals(0.25f, position(0.0), 1e-6f)
            assertEquals(0.375f, position(0.5), 1e-6f)
            assertEquals(0.75f, position(2.0), 1e-6f)
            assertEquals(1f, position(40.0), 1e-6f)
            assertEquals(0f, position(-477.62), 1e-6f)
        }
    }

    private val now = parseDateToEpochMs("2026-12-15 10:00:00")!!
    private val old = BotGeneralInfo(
        bot = bot(1), tradeCount = 40, winningTrades = 20, losingTrades = 10, botStartDate = "2026-11-15 10:00:00"
    )

    @Test
    fun ratedFrom30TradesAnd30Days() {
        assertEquals(emptyList(), tooEarlyToRate(listOf(old), now))
        val fewTrades = old.copy(losingTrades = 9)
        val fewDays = old.copy(botStartDate = "2026-11-15 10:00:01")
        assertEquals(listOf(fewTrades, fewDays), tooEarlyToRate(listOf(old, fewTrades, fewDays), now))
    }

    @Test
    fun aBotWithoutTradesOrAStartDate() {
        assertEquals(emptyList(), tooEarlyToRate(listOf(old.copy(winningTrades = 0, losingTrades = 0, botStartDate = "2026-12-14 10:00:00")), now))
        assertEquals(emptyList(), tooEarlyToRate(listOf(old.copy(botStartDate = "")), now))
        val since = old.copy(botStartDate = "", firstTradeDate = "2026-12-14 10:00:00")
        assertEquals(listOf(since), tooEarlyToRate(listOf(since), now))
    }
}
