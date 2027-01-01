package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.MatchedTrade
import com.codeskraps.freqdroid.domain.backtest.TradeMatch
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class CompareTradesTest {

    private fun trade(open: Double, close: Double?, reason: String = "roi", profit: Double = 0.02): Trade =
        closedTrade(1, 1, profitAbs = 1.0, closeDate = "2025-02-01 12:00:00", openDate = "2025-01-31 12:00:00")
            .copy(openRate = open, closeRate = close, exitReason = reason, profitRatio = profit, isOpen = close == null)

    @Test
    fun pricesThatDifferAreSaidFromTheBotsSide() {
        assertEquals("entry 0.10% higher, exit 1.00% lower", priceDifferences(MatchedTrade(0, trade(1000.0, 1100.0), trade(1001.0, 1089.0))))
        assertNull(priceDifferences(MatchedTrade(0, trade(1000.0, 1100.0), trade(1000.0, 1100.0))))
        // Neither price is an end to compare when one of them hadn't ended.
        assertEquals("entry 0.10% higher", priceDifferences(MatchedTrade(0, trade(1000.0, 1100.0), trade(1001.0, null))))
        assertNull(priceDifferences(MatchedTrade(0, trade(0.0, 1100.0), trade(1001.0, null))))
        assertNull(priceDifferences(MatchedTrade(0, null, trade(1001.0, 1.0))))
    }

    @Test
    fun theMatchIsSaidInWords() {
        val match = TradeMatch(PeriodWindow(0, 1), listOf(
            MatchedTrade(3, trade(1.0, 1.0, profit = 0.02), trade(1.0, 1.0, reason = "exit_signal", profit = 0.01)),
            MatchedTrade(2, null, trade(1.0, 1.0)),
        ))
        assertEquals("1 of 2 trades match", matchTitle(match))
        val notes = matchNotes(match, "Live")
        assertTrue("+2.00% on average in the backtest and +1.00% in Live. 1 ended for another reason." in notes[0], notes[0])
        assertEquals(2, notes.size)
        assertEquals("0 of 1 trade matches", matchTitle(TradeMatch(PeriodWindow(0, 1), match.onlyBot)))
        assertEquals(1, matchNotes(TradeMatch(PeriodWindow(0, 1), match.both), "Live").size)
    }
}
