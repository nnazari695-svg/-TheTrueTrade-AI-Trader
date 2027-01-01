package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.dashboard.bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class SummaryTotalsTest {

    private val usdt = BotGeneralInfo(
        bot = bot(1), stakeCurrency = "USDT", profitClosedCoin = 10.0, profitClosedRatioMean = 0.02,
        tradeCount = 10, winningTrades = 6, losingTrades = 2, profitFactor = 2.0, maxDrawdownPct = 5.0
    )
    private val btc = BotGeneralInfo(
        bot = bot(2), stakeCurrency = "BTC", profitClosedCoin = 0.5, profitClosedRatioMean = 0.04,
        tradeCount = 30, winningTrades = 10, losingTrades = 22, profitFactor = 1.0, maxDrawdownPct = 12.0
    )

    @Test
    fun botsAreCountedTogetherButCurrenciesStayApart() {
        val t = SummaryTotals(listOf(usdt, btc))
        assertEquals(listOf(CurrencyAmount("USDT", 10.0), CurrencyAmount("BTC", 0.5)), t.closedProfit)
        assertEquals(40, t.trades)
        assertEquals(16.0 / 40.0, t.winrate, 1e-9)
        assertEquals(0.035, t.closedRatio, 1e-9)
        assertEquals(1.25, t.profitFactor, 1e-9)
        assertEquals(12.0, t.maxDrawdownPct)
    }

    @Test
    fun profitPerTradeIsPerCurrencyAndOnClosedTrades() {
        val t = SummaryTotals(listOf(usdt.copy(closedTradeCount = 8), usdt.copy(bot = bot(3), profitClosedCoin = 6.0, closedTradeCount = 0, tradeCount = 2), btc))
        assertEquals(listOf(CurrencyAmount("USDT", 16.0 / 10.0), CurrencyAmount("BTC", 0.5 / 30.0)), t.closedPerTrade)
    }

    @Test
    fun aBotWithoutAFactorDoesNotPullTheAverageDown() {
        assertEquals(2.0, SummaryTotals(listOf(usdt, btc.copy(profitFactor = 0.0))).profitFactor, 1e-9)
    }

    @Test
    fun drawdownsAreTheWorstBotsWithItsOwnAmount() {
        val a = usdt.copy(maxDrawdownAbs = 50.0, currentDrawdownPct = 3.0, currentDrawdownAbs = 30.0, currentDrawdownStart = "2026-12-01 00:00:00")
        val b = btc.copy(maxDrawdownAbs = 0.1, maxDrawdownStart = "2026-11-01 00:00:00", maxDrawdownEnd = "2026-11-05 00:00:00")
        val t = SummaryTotals(listOf(a, b))
        assertEquals(Drawdown(b.bot.name, 12.0, 0.1, "BTC", "2026-11-01 00:00:00", "2026-11-05 00:00:00"), t.maxDrawdown)
        assertEquals(Drawdown(a.bot.name, 3.0, 30.0, "USDT", "2026-12-01 00:00:00"), t.currentDrawdown)
    }

    @Test
    fun noDrawdownAtThePeak() {
        val t = SummaryTotals(listOf(usdt.copy(maxDrawdownPct = 0.0)))
        assertNull(t.maxDrawdown)
        assertNull(t.currentDrawdown)
    }

    @Test
    fun openTradesNeedTheClosedCount() {
        assertEquals(2, SummaryTotals(listOf(usdt.copy(closedTradeCount = 8), btc)).openTrades)
    }

    @Test
    fun aDirectionTheBotDoesNotSplitKeepsAllItsFigures() {
        val long = usdt.copy(tradeCount = 7)
        val bot = usdt.copy(longInfo = long)
        assertEquals(long, bot.inDirection(TradeDirection.LONG))
        assertEquals(bot, bot.inDirection(TradeDirection.SHORT))
        assertEquals(bot, bot.inDirection(TradeDirection.ALL))
    }

    @Test
    fun theBestPairMadeTheMostInOneCurrency() {
        val big = usdt.copy(bestPair = "BTC/USDT", bestPairProfit = 2.0, bestPairProfitAbs = 10.0)
        val small = usdt.copy(bot = bot(3), bestPair = "ETH/USDT", bestPairProfit = 5.0, bestPairProfitAbs = 1.0)
        assertEquals("BTC/USDT", SummaryTotals(listOf(big, small)).best?.bestPair)
        // A bot without a best pair doesn't count, nor does its currency.
        assertEquals("BTC/USDT", SummaryTotals(listOf(big, small, btc)).best?.bestPair)
        // By percentage across currencies, or when a bot doesn't send the amount.
        assertEquals("ETH/USDT", SummaryTotals(listOf(big, small.copy(stakeCurrency = "USDC"))).best?.bestPair)
        assertEquals("ETH/USDT", SummaryTotals(listOf(big, small.copy(bestPairProfitAbs = 0.0))).best?.bestPair)
        assertNull(SummaryTotals(listOf(usdt, btc)).best)
    }

    @Test
    fun noBotsGiveZeros() {
        val t = SummaryTotals(emptyList())
        assertEquals(0.0, t.winrate)
        assertEquals(0.0, t.closedRatio)
        assertEquals(0.0, t.profitFactor)
    }
}
