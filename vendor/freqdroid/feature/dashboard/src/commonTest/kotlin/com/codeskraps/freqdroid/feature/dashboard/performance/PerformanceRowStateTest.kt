package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PerformanceRowStateTest {

    private fun trade(
        bot: Long, id: Int, pair: String, profit: Double, close: String?,
        tag: String? = null, exit: String? = null
    ) = Trade(
        botId = bot, tradeId = id, pair = pair, stakeAmount = 100.0, amount = 1.0,
        openDate = "2026-12-01 00:00:00", closeDate = close, openRate = 1.0, closeRate = 1.0,
        profitAbs = profit, profitRatio = profit / 100.0, isOpen = close == null, leverage = null,
        isShort = false, enterTag = tag, exitReason = exit,
    )

    private val now = parseDateToEpochMs("2026-12-20 00:00:00")!!

    private val closed = listOf(
        trade(1, 1, "BTC/USDT", 1.0, "2026-12-02 00:00:00", tag = "ema", exit = "roi"),
        trade(1, 2, "BTC/USDT", -2.0, "2026-12-15 00:00:00", tag = "ema", exit = "stop_loss"),
        trade(2, 1, "BTC/USDT", 4.0, "2026-12-10 00:00:00", tag = "ema", exit = "roi"),
        trade(1, 3, "ETH/BTC", 3.0, "2026-12-11 00:00:00", tag = "ema", exit = "roi"),
    )
    private val open = listOf(trade(1, 9, "BTC/USDT", 0.5, null, tag = "ema"))

    @Test
    fun aPairOnOneBotHasItsTradesNewestFirstAndItsOpenTrade() {
        val s = rowState(AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "BTC/USDT", botId = 1), closed, open, now)
        assertEquals(listOf(2, 1), s.closed.map { it.tradeId })
        assertEquals(listOf(0.0, 1.0, -1.0), s.points.map { it.cumProfit })
        assertEquals(-0.5, s.openProjection)
        assertEquals(1, s.openCount)
        assertEquals(2, s.stats!!.count)
    }

    @Test
    fun allBotsInAPeriod() {
        // Since Dec 9: bot 1's 2 and bot 2's 1.
        val s = rowState(AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "BTC/USDT", period = "between:${parseDateToEpochMs("2026-12-09 00:00:00")}:now"), closed, open, now)
        assertEquals(listOf(1L to 2, 2L to 1), s.closed.map { it.botId to it.tradeId })
    }

    @Test
    fun aTagInOneCurrency() {
        val s = rowState(AppRoute.PerformanceRow(PerformanceTab.ENTRIES, "ema", currency = "BTC"), closed, open, now)
        assertEquals(listOf(3), s.closed.map { it.tradeId })
        assertNull(s.openProjection)
    }

    @Test
    fun anExitReasonHasNoOpenTrades() {
        val s = rowState(AppRoute.PerformanceRow(PerformanceTab.EXITS, "roi", botId = 1), closed, open, now)
        assertEquals(listOf(3, 1), s.closed.map { it.tradeId })
        assertNull(s.openProjection)
        assertEquals(0, s.openCount)
    }

    @Test
    fun aPairRowFromMarketOrAddsTrimsCarriesTheStatsScopeAndPeriod() {
        assertEquals(
            AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "BTC/USDT", botId = 2, period = "last:THREE_MONTHS"),
            pairRowRoute("BTC/USDT", 2, StatsPeriod.Last(StatsPeriod.Preset.THREE_MONTHS))
        )
        assertEquals("", pairRowRoute("BTC/USDT", null, StatsPeriod.All).period)
    }

    @Test
    fun aRowWithoutTradesHasNoStats() {
        val s = rowState(AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "XRP/USDT"), closed, open, now)
        assertNull(s.stats)
        assertEquals(emptyList(), s.points)
    }
}
