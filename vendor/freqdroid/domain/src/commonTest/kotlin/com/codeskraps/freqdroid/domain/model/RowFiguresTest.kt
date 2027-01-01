package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Against what FreqTrade 2026.11's `_generate_result_line` gives for the same trades (Calmar: 2026.12's). */
class RowFiguresTest {

    private var id = 0
    private fun trade(pair: String, open: String, close: String, profit: Double) = Trade(
        botId = 1, tradeId = ++id, pair = pair, stakeAmount = 100.0, amount = 1.0, openDate = "2026-01-$open:00", closeDate = "2026-01-$close:00",
        openRate = 100.0, closeRate = 100.0, profitAbs = profit, profitRatio = profit / 100, isOpen = false, leverage = null, isShort = false, enterTag = null, exitReason = null
    )

    private val trades = listOf(
        trade("A", "01 00:00", "02 06:00", 12.0),
        trade("A", "03 00:00", "03 09:30", -5.5),
        trade("B", "04 00:00", "06 00:00", 7.25),
        trade("A", "05 00:00", "09 00:00", 20.0),
        trade("A", "10 00:00", "11 00:00", -8.0),
        trade("B", "12 00:00", "12 04:00", 3.0),
        trade("A", "15 00:00", "20 12:00", 1.5),
        trade("C", "16 00:00", "17 00:00", -4.0)
    )
    private fun ms(date: String) = tradeTimeMs("2026-01-$date 00:00:00")!!
    private val span = ms("01")..ms("31")

    @Test
    fun aRowHasFreqTradesFigures() {
        val a = rowFigures(trades, 1000.0, span) { it.pair }.getValue("A")
        assertEquals(0.6, a.winRate, 1e-12)
        assertEquals(2.4814814814814814, a.profitFactor!!, 1e-9)
        assertEquals(0.5925925925925928, a.expectancyRatio!!, 1e-9)
        assertEquals(1.2029632689424974, a.sharpe!!, 1e-9)
        assertEquals(10.189319026422826, a.sortino!!, 1e-9)
        assertEquals(31.22270833333333, a.calmar!!, 1e-7)
        assertEquals(0.27243446284049044, a.cagr, 1e-9)
        assertEquals(0.7556, a.sqn!!, 1e-9)
        assertEquals(0.4919481701493725, a.pValue, 1e-9)
        assertEquals(0.007793472966390648, a.maxDrawdown, 1e-12)
        // 2 days, 10:18
        assertEquals(58L * 3_600_000 + 18 * 60_000, a.avgHeldMs)
    }

    @Test
    fun whatHasNothingToDivideByIsLeftOut() {
        val rows = rowFigures(trades, 1000.0, span) { it.pair }
        val winners = rows.getValue("B")
        assertEquals(3.0717800006127636, winners.sharpe!!, 1e-9)
        assertEquals(0.2502285066988543, winners.pValue, 1e-9)
        assertTrue(listOf(winners.profitFactor, winners.expectancyRatio, winners.sortino, winners.calmar).all { it == null })
        val single = rows.getValue("C")
        assertNull(single.sharpe)
        assertNull(single.sqn)
        assertEquals(1.0, single.pValue)
        assertEquals(-12.166666666666668, single.calmar!!, 1e-9)
    }

    @Test
    fun aPeriodCountsItsOwnTradesFromTheBalanceItBeganWith() {
        val window = PeriodWindow(ms("10"), ms("31"))
        val rows = rowFigures(trades, 1000.0, ms("10")..ms("31"), window) { it.pair }
        assertEquals(setOf("A", "B", "C"), rows.keys)
        assertEquals(0.5, rows.getValue("A").winRate)
        // 12 - 5.5 + 7.25 + 20 closed before it; -6.5 in it.
        val began = 1033.75
        assertEquals(kotlin.math.exp(kotlin.math.ln((began - 6.5) / began) * 365 / 21) - 1, rows.getValue("A").cagr, 1e-9)
    }

    @Test
    fun aLongRunsPValueStaysExact() {
        // 400 trades with a mean of a tenth of their deviation: t = 2, or just under with the sample's deviation.
        val many = List(400) { i -> trades[0].copy(tradeId = i, profitAbs = if (i % 2 == 0) 11.0 else -9.0) }
        assertEquals(0.0463, rowFigures(many, 1000.0, span) { "x" }.getValue("x").pValue, 1e-3)
    }
}
