package com.codeskraps.freqdroid.domain.model

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The expected figures are FreqTrade 2026.11's own: `freqtrade.data.metrics` run on the same
 * eight trades (starting balance 1,000) in its Docker image. Calmar is FreqTrade 2026.12's.
 */
class PeriodProfitStatsTest {

    private val bot = Bot(id = 1, name = "Bot", apiUrl = "", username = "", password = "")

    private fun trade(id: Int, open: String, close: String?, profit: Double, pair: String = "BTC/USDT", short: Boolean = false) = Trade(
        botId = 1, tradeId = id, pair = pair, stakeAmount = 100.0, amount = 1.0,
        openDate = open, closeDate = close, openRate = 100.0, closeRate = close?.let { 100.0 },
        profitAbs = profit, profitRatio = profit / 100.0, isOpen = close == null, leverage = null,
        isShort = short, enterTag = null, exitReason = null,
    )

    private val closed = listOf(
        trade(1, "2026-01-02 10:00:00", "2026-01-03 12:00:00", 12.5),
        trade(2, "2026-01-05 08:00:00", "2026-01-05 20:30:00", -7.25, pair = "ETH/USDT"),
        trade(3, "2026-01-09 01:00:00", "2026-01-12 03:00:00", 20.0),
        trade(4, "2026-01-15 14:00:00", "2026-01-16 09:00:00", -15.0, pair = "ETH/USDT", short = true),
        trade(5, "2026-01-20 06:00:00", "2026-01-21 06:00:00", -4.0),
        trade(6, "2026-02-01 00:00:00", "2026-02-02 00:00:00", 9.75, pair = "ETH/USDT"),
        trade(7, "2026-02-10 12:00:00", "2026-02-11 18:00:00", 0.0),
        trade(8, "2026-02-20 09:00:00", "2026-02-22 10:00:00", 30.0, short = true),
    )

    private val from = tradeTimeMs("2026-01-01 00:00:00")!!

    private fun stats(window: PeriodWindow, trades: List<Trade> = closed, fills: List<Fill> = emptyList()) =
        periodProfitStats(BotGeneralInfo(bot = bot), window, trades, fills, startingBalance = 1000.0)

    @Test
    fun matchesFreqTradesMetrics() {
        val s = stats(PeriodWindow(from, null))
        assertEquals(8, s.tradeCount)
        assertEquals(8, s.closedTradeCount)
        // FreqTrade counts a 0 as a win here (profit ratio >= 0), but not in the expectancy.
        assertEquals(5 to 3, s.winningTrades to s.losingTrades)
        assertEquals(46.0, s.profitClosedCoin, 1e-9)
        assertEquals(0.046, s.profitClosedRatio, 1e-12)
        assertEquals(5.75, s.expectancy, 1e-9)
        assertEquals(0.5321428571428573, s.expectancyRatio, 1e-12)
        assertEquals(1.3026506021291622, s.sharpe, 1e-12)
        assertEquals(3.9678769662185367, s.sortino, 1e-12)
        assertEquals(1.0824, s.sqn, 1e-12)
        assertEquals(18.874942434210524, s.calmar, 1e-9)
        assertEquals(0.40773913609122503, s.cagr, 1e-12)
        assertEquals(19.0, s.maxDrawdownAbs, 1e-9)
        assertEquals(1.8532065349914657, s.maxDrawdownPct, 1e-10)
        assertEquals("2026-01-12 03:00:00", s.maxDrawdownStart)
        assertEquals("2026-01-21 06:00:00", s.maxDrawdownEnd)
        assertEquals(0.0, s.currentDrawdownAbs, 1e-12)
        assertEquals("2026-01-12 03:00:00", s.currentDrawdownStart)
        assertEquals("1 day, 8:18:45", s.avgDuration)
        // 72.25 won over 26.25 lost.
        assertEquals(72.25 / 26.25, s.profitFactor, 1e-12)
        assertEquals("2026-01-02 10:00:00", s.firstTradeDate)
        assertEquals("2026-02-20 09:00:00", s.latestTradeDate)
    }

    @Test
    fun onlyTradesClosedInThePeriodCountAndCagrStartsFromTheBalanceThen() {
        // From 1 Feb: trades 6, 7 and 8; 6.25 closed before, so the period starts at 1,006.25.
        val s = stats(PeriodWindow(tradeTimeMs("2026-02-01 00:00:00")!!, null))
        assertEquals(3, s.tradeCount)
        assertEquals(39.75, s.profitClosedCoin, 1e-9)
        // 19 days from trade 6's open to trade 8's.
        assertEquals((1046.0 / 1006.25).pow(365.0 / 19.0) - 1.0, s.cagr, 1e-12)
        assertEquals(0.0, s.maxDrawdownAbs, 1e-12)
    }

    @Test
    fun aStretchThatEndsEarlierLeavesOutLaterAndOpenTrades() {
        val open = trade(9, "2026-02-25 00:00:00", null, 5.0)
        val s = stats(PeriodWindow(from, tradeTimeMs("2026-01-31 23:59:59")!!), closed + open)
        assertEquals(5, s.tradeCount)
        assertEquals(6.25, s.profitClosedCoin, 1e-9)
        assertEquals(6.25, s.profitAllCoin, 1e-9)
        // To now the open trade is in: counted, and in the profit with open trades.
        val now = stats(PeriodWindow(from, null), closed + open)
        assertEquals(9 to 8, now.tradeCount to now.closedTradeCount)
        assertEquals(51.0, now.profitAllCoin, 1e-9)
    }

    @Test
    fun bestPairIsTheMostProfitInCoinOverWhatItsEntriesCost() {
        // BTC: 12.5 + 20 - 4 + 0 + 30 = 58.5 over five 100 stakes; ETH: -12.5.
        val s = stats(PeriodWindow(from, null))
        assertEquals("BTC/USDT", s.bestPair)
        assertEquals(58.5, s.bestPairProfitAbs, 1e-9)
        assertEquals(58.5 / 500.0 * 100.0, s.bestPairProfit, 1e-9)
        // With fills, their cost: trade 1 entered for 250 at 2x leverage, 125.
        val fill = Fill(1, 1, "BTC/USDT", false, "o1", "buy", 2.5, 100.0, tradeTimeMs("2026-01-02 10:00:00"), null)
        val withFill = stats(PeriodWindow(from, null), closed.map { if (it.tradeId == 1) it.copy(leverage = 2.0) else it }, listOf(fill))
        assertEquals(58.5 / 525.0 * 100.0, withFill.bestPairProfit, 1e-9)
        assertEquals(250.0, withFill.tradingVolume, 1e-9)
    }

    @Test
    fun performanceRowsAreProfitOverEntryCostByLabel() {
        val rows = performanceRows(closed, emptyList()) { it.pair }
        assertEquals(listOf("BTC/USDT", "ETH/USDT"), rows.map { it.label })
        assertEquals(StatsRow("BTC/USDT", 58.5 / 500.0 * 100.0, 58.5, 5), rows[0])
        assertEquals(StatsRow("ETH/USDT", -12.5 / 300.0 * 100.0, -12.5, 3), rows[1])
    }

    @Test
    fun longAndShortAreWorkedOutApartWhenTheBotSendsThem() {
        val info = BotGeneralInfo(bot = bot, longInfo = BotGeneralInfo(bot = bot), shortInfo = BotGeneralInfo(bot = bot))
        val s = periodProfitStats(info, PeriodWindow(from, null), closed, emptyList(), 1000.0)
        assertEquals(6, s.longInfo!!.tradeCount)
        assertEquals(2, s.shortInfo!!.tradeCount)
        assertEquals(15.0, s.shortInfo!!.profitClosedCoin, 1e-9)
        assertNull(stats(PeriodWindow(from, null)).longInfo)
    }

    @Test
    fun noTradesInThePeriod() {
        val s = stats(PeriodWindow(tradeTimeMs("2026-06-01 00:00:00")!!, null))
        assertEquals(0, s.tradeCount)
        assertEquals(0.0, s.sharpe)
        assertEquals(100.0, s.expectancyRatio)
        assertEquals("", s.bestPair)
        assertEquals("0:00:00", s.avgDuration)
    }

    @Test
    fun periodsRoundTripAndFilter() {
        val periods = listOf(
            StatsPeriod.All,
            StatsPeriod.Last(StatsPeriod.Preset.THREE_MONTHS),
            StatsPeriod.Between(from, null),
            StatsPeriod.Between(from, from + 5),
        )
        periods.forEach { assertEquals(it, StatsPeriod.decode(it.encode())) }
        assertEquals(StatsPeriod.All, StatsPeriod.decode("nonsense"))
        val now = tradeTimeMs("2026-02-22 10:00:00")!!
        // 30 days back from 22 Feb: trades closed from 23 Jan on.
        assertEquals(listOf(6, 7, 8), closed.inPeriod(StatsPeriod.Last(StatsPeriod.Preset.MONTH), now).map { it.tradeId })
        assertEquals(closed, closed.inPeriod(StatsPeriod.All, now))
        // Year to date from 1 January: everything here is in 2026.
        assertEquals(closed, closed.inPeriod(StatsPeriod.Last(StatsPeriod.Preset.YEAR_TO_DATE), now))
        assertEquals(tradeTimeMs("2026-01-01 00:00:00"), StatsPeriod.Preset.YEAR_TO_DATE.fromMs(now))
        assertEquals(StatsPeriod.Last(StatsPeriod.Preset.YEAR_TO_DATE), StatsPeriod.decode("last:YEAR_TO_DATE"))
    }

}
