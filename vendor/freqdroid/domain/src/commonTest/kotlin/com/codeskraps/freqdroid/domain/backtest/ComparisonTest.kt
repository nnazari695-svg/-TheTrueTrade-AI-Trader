package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComparisonTest {

    private val info = BotGeneralInfoSnapshot(strategy = "S", stakeCurrency = "USDT", profitClosedCoin = 150.0, profitClosedRatio = 0.15, sharpe = 2.5)
        .toDomain(Bot(name = "", apiUrl = "", username = "", password = ""))

    private fun at(date: String) = tradeTimeMs("$date 00:00:00")!!

    private fun trade(id: Int, closed: String?, profit: Double) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0, openDate = "2025-01-01 00:00:00",
        closeDate = closed, openRate = 1.0, closeRate = 1.0, profitAbs = profit, profitRatio = profit / 100.0,
        isOpen = closed == null, leverage = null, isShort = false, enterTag = null, exitReason = null
    )

    private val trades = listOf(
        trade(4, null, 500.0),
        trade(3, "2025-03-10 12:00:00", -55.0),
        trade(2, "2025-02-10 12:00:00", 105.0),
        trade(1, "2025-01-10 12:00:00", 100.0),
    )

    private fun compared(balance: Double = 1000.0, from: String = "2025-01-01", to: String = "2025-04-01") =
        Compared(info, trades, balance, at(from), at(to))

    @Test
    fun allOfItKeepsFreqTradesFigures() {
        val figures = compared().over(null)
        assertEquals(info, figures.info)
        assertEquals(3, figures.closedTrades)
        assertEquals(1000.0, figures.balance)
        assertEquals(listOf(0.0, 10.0, 20.5, 15.0, 15.0), figures.growth.map { it.totalQuote })
        assertEquals(at("2025-04-01"), figures.growth.last().timestampMs)
        assertEquals(10.5, figures.bestDay!!, 1e-9)
        assertEquals(-5.5, figures.worstDay!!, 1e-9)
    }

    @Test
    fun picksDaysAreOfWhatItHadWhenTheyBegan() {
        val figures = compared().over(PeriodWindow(at("2025-02-01"), at("2025-04-01")))
        assertEquals(1100.0, figures.balance)
        assertEquals(2, figures.closedTrades)
        assertEquals(50.0, figures.info.profitClosedCoin, 1e-9)
        assertEquals(50.0 / 1100.0, figures.info.profitClosedRatio, 1e-9)
        assertEquals(50.0 / 11.0, figures.growth.last().totalQuote, 1e-9)
        assertEquals(at("2025-02-01"), figures.growth.first().timestampMs)
    }

    @Test
    fun daysWithoutATradeAreFlat() {
        val figures = compared().over(PeriodWindow(at("2025-02-11"), at("2025-03-01")))
        assertEquals(0, figures.closedTrades)
        assertEquals(listOf(0.0, 0.0), figures.growth.map { it.totalQuote })
        assertNull(figures.bestDay)
    }

    @Test
    fun withoutAStartingBalanceThereAreNoPercentages() {
        val figures = compared(balance = 0.0).over(null)
        assertEquals(emptyList(), figures.growth)
        assertNull(figures.bestDay)
        assertNull(figures.worstDay)
    }

    @Test
    fun theSharedDaysAreFromTheLastStartToTheFirstEnd() {
        val year = compared(from = "2025-01-01", to = "2025-12-31")
        val spring = compared(from = "2025-03-01", to = "2025-06-01")
        assertEquals(PeriodWindow(at("2025-03-01"), at("2025-06-01")), listOf(year, spring).sharedDays())
        assertFalse(listOf(year, spring).coverTheSameDays())
        assertTrue(listOf(year, year).coverTheSameDays())
        assertNull(listOf(spring, compared(from = "2025-06-01", to = "2025-07-01")).sharedDays())
        assertNull(emptyList<Compared>().sharedDays())
    }
}
