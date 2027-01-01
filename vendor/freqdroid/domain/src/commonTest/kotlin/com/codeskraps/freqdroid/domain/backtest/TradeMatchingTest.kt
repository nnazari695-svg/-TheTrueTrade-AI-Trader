package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TradeMatchingTest {

    private val info = BotGeneralInfoSnapshot(strategy = "S", timeframe = "1h").toDomain(Bot(name = "", apiUrl = "", username = "", password = ""))

    private fun at(time: String) = tradeTimeMs("2025-01-$time:00")!!

    /** Opened on [time] ("02 10:00") of January. */
    private fun trade(
        id: Int, time: String, pair: String = "BTC/USDT", short: Boolean = false, reason: String? = "roi", profit: Double = 0.02, amount: Double = 1.0
    ) = Trade(
        botId = 1, tradeId = id, pair = pair, stakeAmount = 100.0, amount = amount, openDate = "2025-01-$time:00",
        closeDate = reason?.let { "2025-01-30 00:00:00" }, openRate = 1.0, closeRate = 1.0, profitAbs = 1.0, profitRatio = profit,
        isOpen = reason == null, leverage = null, isShort = short, enterTag = null, exitReason = reason
    )

    private fun side(vararg trades: Trade, from: String = "01 00:00", to: String = "31 00:00") = Compared(info, trades.toList(), 0.0, at(from), at(to))

    private fun ids(match: TradeMatch?) = match!!.trades.map { it.run?.tradeId to it.bot?.tradeId }

    @Test
    fun theSamePairDirectionAndCandleIsTheSameTrade() {
        val run = side(trade(1, "02 10:00"), trade(2, "03 10:00", pair = "ETH/USDT"), trade(3, "04 10:00", short = true), trade(4, "05 10:00"))
        val bot = side(trade(11, "02 10:02"), trade(12, "03 10:00"), trade(13, "04 10:00"), trade(14, "05 12:00"))
        val match = matchTrades(run, bot)!!
        assertEquals(listOf(1 to 11), match.both.map { it.run?.tradeId to it.bot?.tradeId })
        assertEquals(setOf(2, 3, 4), match.onlyRun.map { it.run?.tradeId }.toSet())
        assertEquals(setOf(12, 13, 14), match.onlyBot.map { it.bot?.tradeId }.toSet())
        assertEquals(7, match.trades.size)
    }

    @Test
    fun eachTakesTheClosestAndOnlyOnce() {
        // The bot's second is within reach of both.
        val run = side(trade(1, "02 10:00"), trade(2, "02 11:00"))
        assertEquals(listOf(2 to 12, 1 to 11), ids(matchTrades(run, side(trade(11, "02 10:01"), trade(12, "02 11:01")))))
        assertEquals(listOf(2 to 12, 1 to null), ids(matchTrades(run, side(trade(12, "02 11:01")))))
        // A candle late, as when the bot was busy.
        assertEquals(listOf(1 to 11), ids(matchTrades(side(trade(1, "02 10:00")), side(trade(11, "02 11:01")))))
    }

    @Test
    fun onlyTheTimeBothCoverCounts() {
        val run = side(trade(1, "02 10:00"), trade(2, "05 00:00"), trade(3, "10 10:00"), to = "20 00:00")
        // It started a minute into the candle of the second.
        val bot = side(trade(12, "05 00:01"), trade(14, "25 10:00"), from = "05 00:01")
        val match = matchTrades(run, bot)!!
        assertEquals(listOf(3 to null, 2 to 12), ids(match))
        assertEquals(at("05 00:01")..at("20 00:00"), match.days.fromMs..match.days.toMs!!)
        assertNull(matchTrades(side(from = "01 00:00", to = "02 00:00"), side(from = "03 00:00")))
    }

    @Test
    fun oneThatHadntEndedMatchesButItsEndIsntCompared() {
        val run = side(trade(1, "02 10:00", reason = "force_exit"), trade(2, "03 10:00"), trade(3, "04 10:00", profit = 0.04))
        val bot = side(trade(11, "02 10:00"), trade(12, "03 10:00", reason = null), trade(13, "04 10:00", profit = 0.01, reason = "exit_signal"))
        val match = matchTrades(run, bot)!!
        assertEquals(3, match.both.size)
        assertEquals(1, match.endedCount)
        assertEquals(1, match.otherReasons)
        assertEquals(0.04, match.runProfit!!, 1e-9)
        assertEquals(0.01, match.botProfit!!, 1e-9)
    }

    @Test
    fun anEntryThatHasntFilledIsNoTrade() =
        assertTrue(matchTrades(side(), side(trade(11, "02 10:00", reason = null, amount = 0.0)))!!.trades.isEmpty())

    @Test
    fun aStopKeptOnTheExchangeIsTheSameReason() {
        fun differs(run: String, bot: String) = MatchedTrade(0, trade(1, "02 10:00", reason = run), trade(2, "02 10:00", reason = bot)).otherReason
        assertFalse(differs("trailing_stop_loss", "stoploss_on_exchange"))
        assertFalse(differs("roi", "roi"))
        assertTrue(differs("roi", "stoploss_on_exchange"))
        assertTrue(differs("stop_loss", "exit_signal"))
    }
}
