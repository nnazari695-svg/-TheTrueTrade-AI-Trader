package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OverviewPeriodStatsTest {

    private fun pad(v: Int) = v.toString().padStart(2, '0')

    /** Trade [i] closes on day i/24, hour i%24 of January-April 2026 (2500 trades ≈ 104 days). */
    private fun closed(i: Int, profitAbs: Double): Trade {
        val dayOfYear = i / 24
        val monthLengths = intArrayOf(31, 28, 31, 30, 31)
        var month = 0
        var day = dayOfYear
        while (day >= monthLengths[month]) { day -= monthLengths[month]; month++ }
        val date = "2026-${pad(month + 1)}-${pad(day + 1)} ${pad(i % 24)}:00:00"
        return Trade(
            botId = 1, tradeId = i + 1, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
            openDate = date, closeDate = date, openRate = 1.0, closeRate = 1.0,
            profitAbs = profitAbs, profitRatio = profitAbs / 100.0, isOpen = false, leverage = null,
            isShort = false, enterTag = null, exitReason = null,
        )
    }

    // Newest first, as the local query returns them. Every third trade loses 1, the rest win 2.
    private val history = (0 until 2_500).map { closed(it, if (it % 3 == 0) -1.0 else 2.0) }.reversed()

    @Test
    fun allPeriodCoversEveryTradeBeyondTheOldCap() {
        val all = closedTradesInPeriod(history, cutoffMs = 0L)
        val stats = computePeriodStats(all, startingBalance = 10_000.0)

        assertEquals(2_500, stats.total)
        val losses = (0 until 2_500).count { it % 3 == 0 }
        assertEquals(2_500 - losses, stats.wins)
        assertEquals((2_500 - losses) * 2.0 - losses, stats.pnl)
        assertEquals(stats.wins * 100.0 / 2_500, stats.winRatePct, 1e-9)
        assertEquals(stats.pnl / 10_000.0 * 100.0, stats.roePct!!, 1e-9)
    }

    @Test
    fun periodTradesAreAscendingAndCutAtTheCutoff() {
        val cutoff = parseDateToEpochMs("2026-04-01 00:00:00")!!
        val period = closedTradesInPeriod(history, cutoff)

        assertTrue(period.isNotEmpty())
        assertTrue(period.all { parseDateToEpochMs(it.closeDate!!)!! >= cutoff })
        assertEquals(period.sortedBy { parseDateToEpochMs(it.closeDate!!) }, period)
        // Trades 2160..2499 close from Apr 1 00:00 on (day 90 = Apr 1).
        assertEquals(340, period.size)
    }

    @Test
    fun noStartingBalanceMeansNoRoe() {
        assertEquals(null, computePeriodStats(closedTradesInPeriod(history, 0L), startingBalance = 0.0).roePct)
    }

    @Test
    fun breakEvenTradesCountAsWinsAsInFreqTrade() {
        val trades = listOf(closed(0, 0.0), closed(1, -1.0), closed(2, 1.0))
        assertEquals(2, computePeriodStats(trades, startingBalance = 100.0).wins)
    }

    @Test
    fun profitFactorIsTheWinsProfitOverTheLossesLoss() {
        val trades = listOf(closed(0, 3.0), closed(1, -1.0), closed(2, 1.0), closed(3, -1.0))
        assertEquals(2.0, computePeriodStats(trades, startingBalance = 100.0).profitFactor!!, 1e-9)
    }

    @Test
    fun noLossGivesNoProfitFactor() {
        assertEquals(null, computePeriodStats(listOf(closed(0, 1.0)), startingBalance = 100.0).profitFactor)
        assertEquals(null, computePeriodStats(emptyList(), startingBalance = 100.0).profitFactor)
    }

    @Test
    fun metricsUseTheWholeHistory() {
        // Drawdown sits in the oldest trades: a cap at the newest 1000 would hide it.
        val trades = (0 until 2_000).map { i ->
            closed(i, if (i in 10 until 20) -50.0 else 1.0)
        }
        val metrics = computeTradeMetrics(trades, emptyList(), startingBalance = 10_000.0)!!
        val capped = computeTradeMetrics(trades.takeLast(1_000), emptyList(), startingBalance = 10_000.0)!!

        assertTrue(metrics.maxDrawdownPct > 4.0, "${metrics.maxDrawdownPct}")
        assertEquals(0.0, capped.maxDrawdownPct)
    }

    @Test
    fun noClosedTradeOrNoStartingBalanceGiveNoMetrics() {
        assertEquals(null, computeTradeMetrics(emptyList(), listOf(closed(0, 1.0).copy(isOpen = true)), 100.0))
        assertEquals(null, computeTradeMetrics(listOf(closed(0, 1.0)), emptyList(), 0.0))
    }

    @Test
    fun oneTradeOpenedAtOneMomentHasZeroRatios() {
        val metrics = computeTradeMetrics(listOf(closed(0, 1.0)), emptyList(), 100.0)!!
        assertEquals(0.0, metrics.sharpe)
        assertEquals(0.0, metrics.sortino)
    }

    /** A trade as FreqTrade lists it; [close] null for an open one. */
    private fun ft(id: Int, open: String, close: String?, profitAbs: Double) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
        openDate = open, closeDate = close, openRate = 1.0, closeRate = close?.let { 1.0 },
        profitAbs = profitAbs, profitRatio = profitAbs / 100.0, isOpen = close == null,
        leverage = null, isShort = false, enterTag = null, exitReason = null,
    )

    // Expected values from FreqTrade's calculate_sharpe / calculate_sortino /
    // calculate_max_drawdown (freqtrade/data/metrics.py) worked out with numpy for these trades.
    @Test
    fun matchesFreqTradeWithAnOpenTradeInTheRange() {
        val trades = listOf(
            ft(1, "2026-01-01 10:00:00", "2026-01-02 09:00:00", 12.5),
            ft(2, "2026-01-03 08:00:00", "2026-01-03 20:00:00", -7.25),
            ft(3, "2026-01-05 12:00:00", "2026-01-06 01:00:00", 30.0),
            ft(4, "2026-01-07 00:30:00", "2026-01-08 16:00:00", -18.0),
            ft(5, "2026-01-09 11:00:00", "2026-01-09 23:00:00", -4.5),
            ft(6, "2026-01-12 06:00:00", "2026-01-13 06:00:00", 9.75),
            ft(7, "2026-01-15 18:00:00", null, -3.0),
        )
        val closed = closedTradesInPeriod(trades.filterNot { it.isOpen }.reversed(), 0L)
        val metrics = computeTradeMetrics(closed, trades.filter { it.isOpen }, startingBalance = 1_000.0)!!

        assertEquals(1.9658169971548731, metrics.sharpe, 1e-9)
        assertEquals(5.2711506599437, metrics.sortino, 1e-9)
        assertEquals(2.173388070514368, metrics.maxDrawdownPct, 1e-9)
    }

    // The test bot's trades (testBot/run.sh) and what its FreqTrade's /profit and /balance
    // returned for them: starting_capital 990, sharpe and sortino -15151.797564442853,
    // max_drawdown 0.0004036904141414216, profit_closed_ratio -0.00040369041414141415.
    @Test
    fun matchesTheTestBotsProfitEndpoint() {
        val closed = listOf(
            ft(1, "2026-12-01 18:59:47", "2026-12-01 18:59:50", -0.19932283),
            ft(2, "2026-12-01 18:59:48", "2026-12-01 18:59:50", -0.20033068),
        )
        val open = listOf(
            ft(3, "2026-12-01 18:59:48", null, -10.29199932),
            ft(4, "2026-12-01 18:59:49", null, -7.25028768),
        )
        val metrics = computeTradeMetrics(closed, open, startingBalance = 990.0)!!

        assertEquals(-15151.797564442853, metrics.sharpe, 1e-6)
        assertEquals(-15151.797564442853, metrics.sortino, 1e-6)
        assertEquals(0.0004036904141414216 * 100.0, metrics.maxDrawdownPct, 1e-12)
        assertEquals(-0.00040369041414141415 * 100.0, computePeriodStats(closed, 990.0).roePct!!, 1e-12)
    }

    @Test
    fun noLosingTradeGivesFreqTradesNotOptimalSortino() {
        val trades = listOf(
            ft(1, "2026-02-01 00:00:00", "2026-02-01 12:00:00", 5.0),
            ft(2, "2026-02-03 00:00:00", "2026-02-03 12:00:00", 8.0),
            ft(3, "2026-02-10 00:00:00", "2026-02-10 12:00:00", 2.0),
        )
        val metrics = computeTradeMetrics(trades, emptyList(), startingBalance = 500.0)!!

        assertEquals(12.9992877297751, metrics.sharpe, 1e-9)
        assertEquals(-100.0, metrics.sortino)
        assertEquals(0.0, metrics.maxDrawdownPct)
    }

    @Test
    fun cumulativeRunsFromThePeriodStartWithTheOpenTradesAfterIt() {
        val period = closedTradesInPeriod(history.take(3), cutoffMs = 0L) // trades 2497, 2498, 2499
        val points = cumulativePoints(period)

        // 0 when the first one opened, then win 2, win 2, lose 1
        assertEquals(listOf(0.0, 2.0, 4.0, 3.0), points.map { it.cumProfit })
        assertEquals(
            (listOf(period.first().openDate) + period.map { it.closeDate!! }).map { parseDateToEpochMs(it) },
            points.map { it.timestampMs }
        )
        assertEquals(3.0 - 0.5, openProjection(points, listOf(closed(0, -0.5).copy(isOpen = true))))
        assertEquals(null, openProjection(points, emptyList()))
        assertEquals(1.5, openProjection(emptyList(), listOf(closed(0, 1.5))))
    }

    @Test
    fun noClosedTradesGiveNoCumulativePoints() {
        assertEquals(emptyList(), cumulativePoints(emptyList()))
    }

    @Test
    fun equityStartsAtThePeriodStartWhenTheHistoryIsOlder() {
        assertEquals(5_000L, equityWindowStartMs(cutoffMs = 5_000L, historyStartMs = 1_000L, firstPointMs = 5_200L))
    }

    @Test
    fun equityStartsAtTheHistoryWhenThePeriodIsLonger() {
        assertEquals(3_000L, equityWindowStartMs(cutoffMs = 1_000L, historyStartMs = 3_000L, firstPointMs = 3_000L))
    }

    @Test
    fun equityOnAllStartsAtTheFirstPoint() {
        assertEquals(3_000L, equityWindowStartMs(cutoffMs = 0L, historyStartMs = 3_000L, firstPointMs = 3_000L))
    }

    private val daily = listOf(WalletPoint(0L, 100.0), WalletPoint(1_000L, 200.0), WalletPoint(2_000L, 300.0))

    @Test
    fun equityRunsFromTheCutoffToTheBalanceNow() {
        assertEquals(
            listOf(WalletPoint(1_500L, 250.0), WalletPoint(2_000L, 300.0), WalletPoint(2_500L, 280.0)),
            equityPoints(daily, cutoffMs = 1_500L, live = WalletPoint(2_500L, 280.0))
        )
    }

    @Test
    fun equityIsALineWithoutABalance() {
        assertEquals(
            listOf(WalletPoint(1_500L, 250.0), WalletPoint(2_000L, 300.0)),
            equityPoints(daily, cutoffMs = 1_500L, live = null)
        )
    }

    @Test
    fun equityReachesTheBalanceWhenTodaysPointIsMissing() {
        assertEquals(
            listOf(WalletPoint(2_500L, 350.0), WalletPoint(3_000L, 400.0)),
            equityPoints(daily, cutoffMs = 2_500L, live = WalletPoint(3_000L, 400.0))
        )
    }

    @Test
    fun equityStartsAtTheFirstPointOfANewBot() {
        val live = WalletPoint(500L, 110.0)
        assertEquals(listOf(daily[0], live), equityPoints(daily.take(1), cutoffMs = -500L, live = live))
    }

    @Test
    fun equityLeavesOutAnOldBalance() {
        assertEquals(
            listOf(WalletPoint(2_000L, 300.0)),
            equityPoints(daily, cutoffMs = 2_000L, live = WalletPoint(1_800L, 1.0))
        )
        assertEquals(emptyList(), equityPoints(daily, cutoffMs = 5_000L, live = WalletPoint(3_000L, 1.0)))
        assertEquals(emptyList(), equityPoints(emptyList(), cutoffMs = 0L, live = WalletPoint(3_000L, 1.0)))
    }

    @Test
    fun equityOnAllIsTheWholeHistoryAndTheBalanceNow() {
        val live = WalletPoint(2_500L, 280.0)
        assertEquals(daily + live, equityPoints(daily, cutoffMs = 0L, live = live))
        assertEquals(daily, equityPoints(daily, cutoffMs = 0L, live = null))
    }
}
