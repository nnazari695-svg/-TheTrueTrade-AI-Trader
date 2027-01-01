package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.feature.dashboard.NoRemote
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import com.codeskraps.freqdroid.feature.dashboard.openTrade
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class MarketTest : StatsTestBase() {

    private fun trade(id: Int, pair: String, open: Double, close: Double, profit: Double, day: Int, botId: Long = 1) =
        closedTrade(botId, id, profitAbs = profit, openDate = "2026-10-0$day 00:00:00", closeDate = "2026-10-0$day 12:00:00")
            .copy(pair = pair, openRate = open, closeRate = close)

    @Test
    fun aPairGoesFromItsFirstEntryToNow() {
        val market = assertNotNull(
            market(
                listOf(
                    trade(2, "BTC/USDT", open = 150.0, close = 160.0, profit = 6.0, day = 3),
                    trade(1, "BTC/USDT", open = 100.0, close = 110.0, profit = 10.0, day = 1),
                    trade(3, "ETH/USDT", open = 50.0, close = 45.0, profit = -10.0, day = 2),
                ),
                mapOf(BotPair(1, "BTC/USDT") to 120.0, BotPair(1, "ETH/USDT") to 20.0)
            )
        )
        // ETH lost 10% of a stake where holding lost 60%: the furthest ahead.
        assertEquals(listOf("ETH/USDT", "BTC/USDT"), market.pairs.map { it.pair })
        val (eth, btc) = market.pairs
        assertEquals(-60.0, eth.heldPct, 1e-9)
        assertEquals(-10.0, eth.botPct, 1e-9)
        assertEquals(20.0, btc.heldPct, 1e-9)
        assertEquals(16.0, btc.botPct, 1e-9)
        assertEquals(-20.0, market.changePct, 1e-9)
        assertEquals(1, market.beaten)
        assertEquals(0, market.stale)
    }

    @Test
    fun withoutACurrentPriceItEndsAtTheLastTrade() {
        val market = assertNotNull(
            market(
                listOf(
                    trade(1, "BTC/USDT", open = 100.0, close = 110.0, profit = 1.0, day = 1),
                    trade(2, "BTC/USDT", open = 120.0, close = 130.0, profit = 1.0, day = 2),
                ),
                emptyMap()
            )
        )
        assertEquals(30.0, market.pairs.single().heldPct, 1e-9)
        assertTrue(market.pairs.single().isStale)
    }

    @Test
    fun anOpenTradesLiveRateGoesFirstAndItsProfitCounts() {
        val open = openTrade(1, 2, profitAbs = 3.0).copy(openRate = 100.0, currentRate = 150.0, totalProfitAbs = 5.0)
        val pair = assertNotNull(market(listOf(open), mapOf(BotPair(1, "ETH/USDT") to 999.0))).pairs.single()
        assertEquals(50.0, pair.heldPct, 1e-9)
        assertEquals(5.0, pair.botPct, 1e-9)
        assertEquals(false, pair.isStale)
    }

    @Test
    fun twoBotsOnAPairPutInAStakeEach() {
        val pair = assertNotNull(
            market(
                listOf(
                    trade(1, "BTC/USDT", open = 100.0, close = 100.0, profit = 10.0, day = 1),
                    trade(1, "BTC/USDT", open = 100.0, close = 100.0, profit = 20.0, day = 1, botId = 2),
                ),
                emptyMap()
            )
        ).pairs.single()
        assertEquals(15.0, pair.botPct, 1e-9)
    }

    @Test
    fun anEntryWaitingToFillIsNoTrade() {
        assertNull(market(listOf(openTrade(1, 1).copy(amount = 0.0)), emptyMap()))
        assertNull(market(emptyList(), emptyMap()))
    }

    @Test
    fun pricesAreAskedOfWhitelistedPairsOnly() = statsTest(bot(1), bot(2)) { rig ->
        rig.pairlists[1] = PairlistInfo(whitelist = listOf("BTC/USDT", "SOL/USDT"))
        rig.generals[1] = BotGeneralInfoSnapshot(stakeCurrency = "USDT", profitAllCoin = 50.0)
        rig.balances[1] = BalanceInfo(startingCapital = 1000.0)
        rig.trades.trades.value = listOf(
            trade(1, "BTC/USDT", open = 100.0, close = 110.0, profit = 1.0, day = 1),
            trade(2, "OLD/USDT", open = 10.0, close = 5.0, profit = 1.0, day = 1),
        )
        val asked = mutableListOf<List<String>>()
        val remote = object : BotStatsRemoteDataSource by NoRemote() {
            override suspend fun fetchLastPrices(bot: Bot, pairs: List<String>): Map<String, Double> {
                asked += pairs
                return pairs.associateWith { 200.0 }
            }
        }
        val model = MarketViewModel(rig.botSource, rig.trades, rig.cache, remote, rig.engine)
        runCurrent()
        assertTrue(model.state.value.pricesPending)

        model.startAutoSync()
        runCurrent()
        assertEquals(listOf(listOf("BTC/USDT")), asked)
        val state = model.state.value
        assertEquals(false, state.pricesPending)
        assertEquals(mapOf("BTC/USDT" to 100.0, "OLD/USDT" to -50.0), state.market!!.pairs.associate { it.pair to it.heldPct })
        assertEquals(1, state.market.stale)
        // Bot 2 has no figures yet, so there's no return to show for both.
        assertNull(state.bot)

        model.setScope(1)
        runCurrent()
        assertEquals(5.0, model.state.value.bot!!.pct, 1e-9)
        model.stopAutoSync()
    }

    @Test
    fun pricesAreAskedOnceTheTradesArrive() = statsTest(bot(1)) { rig ->
        rig.pairlists[1] = PairlistInfo(whitelist = listOf("BTC/USDT"))
        val remote = object : BotStatsRemoteDataSource by NoRemote() {
            override suspend fun fetchLastPrices(bot: Bot, pairs: List<String>): Map<String, Double> = pairs.associateWith { 200.0 }
        }
        val model = MarketViewModel(rig.botSource, rig.trades, rig.cache, remote, rig.engine)
        model.startAutoSync()
        runCurrent()
        assertNull(model.state.value.market)

        rig.trades.trades.value = listOf(trade(1, "BTC/USDT", open = 100.0, close = 110.0, profit = 1.0, day = 1))
        runCurrent()
        assertEquals(false, model.state.value.pricesPending)
        assertEquals(100.0, model.state.value.market!!.changePct, 1e-9)
        model.stopAutoSync()
    }
}
