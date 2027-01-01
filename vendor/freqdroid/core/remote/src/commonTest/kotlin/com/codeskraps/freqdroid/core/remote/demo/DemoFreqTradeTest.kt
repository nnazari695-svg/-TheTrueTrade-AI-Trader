package com.codeskraps.freqdroid.core.remote.demo

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.demo.DemoMarket.HOUR_MS
import com.codeskraps.freqdroid.core.remote.dto.ForceEnterPayload
import com.codeskraps.freqdroid.core.remote.dto.ForceExitPayload
import com.codeskraps.freqdroid.core.remote.dto.toCandles
import com.codeskraps.freqdroid.core.remote.dto.toIndicatorData
import com.codeskraps.freqdroid.core.remote.dto.toWalletHistory
import com.codeskraps.freqdroid.domain.model.DemoBot
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.codeskraps.freqdroid.core.remote.dto.LockPayloadDto
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(kotlin.time.ExperimentalTime::class)
class DemoFreqTradeTest {

    // 2026-11-12 10:17:00 UTC
    private val t0 = 1_794_478_620_000L

    private fun demoAt(ms: Long) = DemoFreqTrade(now = { ms })

    @Test
    fun formatsDatesLikeFreqTrade() {
        assertEquals("2026-01-01 00:00:00", DemoFreqTrade.formatDate(DemoFreqTrade.ANCHOR_MS))
        assertEquals("2026-11-12 10:17:00", DemoFreqTrade.formatDate(t0))
        assertEquals("2024-02-29 23:59:59", DemoFreqTrade.formatDate(1_709_251_199_000L))
        assertEquals("5:02:11", DemoFreqTrade.formatDuration((5 * 3600 + 2 * 60 + 11) * 1000L))
        assertEquals("1 day, 2:03:04", DemoFreqTrade.formatDuration((86_400 + 2 * 3600 + 3 * 60 + 4) * 1000L))
    }

    @Test
    fun openTradesCarryStrategyDataClosedOnesNone() = runTest {
        val demo = demoAt(t0)
        val open = demo.status().first()
        val data = demo.customData(open.tradeId).single()
        assertEquals(open.tradeId, data.tradeId)
        assertEquals(listOf("dca_count", "stage", "target_rate"), data.customData.map { it.key })
        // FreqTrade's ISO dates, which the Trade screen parses.
        assertTrue(data.customData.all { it.createdAt.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}""")) })

        val closed = demo.trades(500, 0).trades.first { !it.isOpen }
        assertEquals(emptyList(), demo.customData(closed.tradeId))
        val e = assertFailsWith<BotApiException> { demo.customData(999_999) }
        assertEquals(404, e.statusCode)
    }

    @Test
    fun aPlausibleHost() = runTest {
        val sys = demoAt(t0).sysInfo()
        assertEquals(4, sys.cpuCount)
        assertEquals(4, sys.cpuPct.size)
        assertTrue(sys.cpuAvg!! in 0.0..100.0)
        assertTrue(sys.ramPct in 0.0..100.0)
        assertEquals(setOf("1m", "5m", "15m"), sys.cpuLoadAvg.keys)
    }

    @Test
    fun sameHistoryAfterARestart() = runTest {
        val a = Json.encodeToString(demoAt(t0).trades(500, 0))
        val b = Json.encodeToString(demoAt(t0).trades(500, 0))
        assertEquals(a, b)
    }

    @Test
    fun aClosedTradeStaysTheSameAsTimePasses() = runTest {
        val earlier = demoAt(t0).trades(500, 0).trades
        val later = demoAt(t0 + 5 * HOUR_MS).trades(500, 0).trades.associateBy { it.tradeId }
        val stillInWindow = earlier.filter { it.tradeId in later }
        assertTrue(stillInWindow.size > earlier.size - 5)
        for (t in stillInWindow) assertEquals(t, later.getValue(t.tradeId))
    }

    @Test
    fun aBusyButPlausibleBot() = runTest {
        var hoursWithoutOpenTrades = 0
        var samples = 0
        var maxOpen = 0
        var ms = t0
        while (ms < t0 + 60 * 24 * HOUR_MS) {
            val open = demoAt(ms).status()
            if (open.isEmpty()) hoursWithoutOpenTrades++
            maxOpen = maxOf(maxOpen, open.size)
            assertEquals(open.size, open.map { it.pair }.toSet().size, "one trade per pair")
            samples++
            ms += 3 * HOUR_MS
        }
        assertTrue(hoursWithoutOpenTrades * 10 < samples, "rarely no open trade: $hoursWithoutOpenTrades of $samples")
        assertTrue(maxOpen <= 8, "max open $maxOpen")

        val profit = demoAt(t0).profit()
        assertTrue(profit.closedTradeCount in 90..130, "closed ${profit.closedTradeCount}")
        assertTrue(profit.winrate in 0.5..0.8, "winrate ${profit.winrate}")
        assertTrue(profit.profitClosedCoin > 0, "profitable overall: ${profit.profitClosedCoin}")
        assertEquals(profit.closedTradeCount, demoAt(t0).trades(1, 0).totalTrades)
    }

    @Test
    fun theBalanceAddsUp() = runTest {
        val demo = demoAt(t0)
        val balance = demo.balance()
        val profit = demo.profit()
        // Total = starting capital + all profit, give or take the exit fee on open positions.
        val expected = DemoFreqTrade.STARTING_CAPITAL + profit.profitAllCoin
        val openStake = demo.count().totalStake
        assertTrue(kotlin.math.abs(balance.total - expected) <= openStake * 0.0011 + 0.01, "${balance.total} vs $expected")
    }

    @Test
    fun theBestPairMadeTheMostMoney() = runTest {
        var ms = t0
        repeat(12) {
            val demo = demoAt(ms)
            val profit = demo.profit()
            val top = demo.trades(500, 0).trades.groupBy { it.pair.substringBefore(':') }
                .mapValues { (_, of) -> of.sumOf { it.profitAbs } }.maxByOrNull { it.value }!!
            assertEquals(top.key, profit.bestPair.substringBefore(':'), DemoFreqTrade.formatDate(ms))
            assertEquals(top.value, profit.bestPairProfitAbs, 0.05, DemoFreqTrade.formatDate(ms))
            ms += 5 * 24 * HOUR_MS
        }
    }

    @Test
    fun aFuturesBotThatShortsAndAdjustsPositions() = runTest {
        val demo = demoAt(t0)
        val config = demo.config()
        assertEquals("futures", config.tradingMode)
        assertEquals(true, config.shortAllowed)
        assertTrue(config.positionAdjustmentEnable)

        val closed = demo.trades(500, 0).trades
        val shorts = closed.filter { it.isShort }
        // Enough of each for Stats → Long / Short and Adds / trims to have something to say.
        assertTrue(shorts.size in 15..45, "shorts ${shorts.size} of ${closed.size}")
        val withAdds = closed.filter { t -> t.orders.count { it.ftOrderSide == if (t.isShort) "sell" else "buy" } > 1 }
        val withTrims = closed.filter { t -> t.orders.count { it.ftOrderSide == if (t.isShort) "buy" else "sell" } > 1 }
        assertTrue(withAdds.size >= 15, "adds ${withAdds.size}")
        assertTrue(withTrims.size >= 10, "trims ${withTrims.size}")

        for (t in closed) {
            val entrySide = if (t.isShort) "sell" else "buy"
            val (entries, exits) = t.orders.partition { it.ftOrderSide == entrySide }
            // What went in comes out; the open rate is the average entry; orders are in time order.
            assertEquals(entries.sumOf { it.amount }, exits.sumOf { it.amount }, 1e-6, "trade ${t.tradeId}")
            val average = entries.sumOf { it.amount * it.safePrice } / entries.sumOf { it.amount }
            assertEquals(average, t.openRate, average * 1e-3, "trade ${t.tradeId}")
            assertEquals(t.orders.map { it.orderFilledTimestamp }, t.orders.map { it.orderFilledTimestamp }.sortedBy { it })
            assertEquals(t.closeRate, exits.last().safePrice)
        }
        // A short wins when the price falls.
        for (t in shorts.filter { s -> s.orders.size == 2 }) {
            val fell = t.closeRate!! < t.openRate
            assertEquals(fell, t.profitAbs > 0, "short ${t.tradeId}")
        }
        val profit = demo.profit()
        assertTrue(profit.winrate in 0.5..0.8, "winrate ${profit.winrate}")
    }

    @Test
    fun profitableWhicheverMonthYouLook() = runTest {
        // Adds land on dips and trims on highs, so position adjustment helps, as it should.
        var ms = t0
        repeat(12) {
            val profit = demoAt(ms).profit()
            assertTrue(profit.profitClosedCoin > 0, "${DemoFreqTrade.formatDate(ms)}: ${profit.profitClosedCoin}")
            assertTrue(profit.winrate in 0.5..0.8, "${DemoFreqTrade.formatDate(ms)}: winrate ${profit.winrate}")
            ms += 5 * 24 * HOUR_MS
        }
    }

    @Test
    fun forceShortEntry() = runTest {
        val demo = demoAt(t0)
        val openPairs = demo.status().map { it.pair }.toSet()
        val free = DemoMarket.pairs.map { it.symbol }.first { it !in openPairs }
        demo.forceEnter(ForceEnterPayload(pair = free, side = "short"))
        val entered = demo.status().single { it.pair == free }
        assertTrue(entered.isShort)
        assertEquals("sell", entered.orders.single().ftOrderSide)
        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = free, side = "sideways")) }
        val other = DemoMarket.pairs.map { it.symbol }.first { it !in openPairs && it != free }
        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = other, leverage = 3.0)) }

        demo.forceExit(ForceExitPayload(tradeId = entered.tradeId.toString(), amount = entered.amount / 2))
        demo.forceExit(ForceExitPayload(tradeId = entered.tradeId.toString()))
        val exits = demo.trade(entered.tradeId).orders.drop(1)
        assertEquals(listOf("buy", "buy"), exits.map { it.ftOrderSide })
        assertEquals(entered.amount, exits.sumOf { it.amount }, 1e-6)
    }

    @Test
    fun aUsersPartialExitStopsTheScheduledLegs() = runTest {
        // An open trade the schedule adds to later: the user's partial exit comes first, so the
        // add doesn't happen and the amounts still add up when it closes.
        var ms = t0
        while (ms < t0 + 20 * 24 * HOUR_MS) {
            val demo = demoAt(ms)
            val later = demoAt(ms + 2 * 24 * HOUR_MS)
            val laterById = later.trades(500, 0).trades.associateBy { it.tradeId }
            val candidate = demo.status().firstOrNull { t ->
                val done = laterById[t.tradeId] ?: return@firstOrNull false
                done.orders.size > t.orders.size + 1
            }
            if (candidate != null) {
                val stepped = DemoFreqTrade(now = { ms })
                stepped.forceExit(ForceExitPayload(tradeId = candidate.tradeId.toString(), amount = candidate.amount / 4))
                val after = stepped.trade(candidate.tradeId)
                val entrySide = if (after.isShort) "sell" else "buy"
                val (entries, exits) = after.orders.partition { it.ftOrderSide == entrySide }
                assertEquals(entries.sumOf { it.amount } - exits.sumOf { it.amount }, after.amount, 1e-6)
                return@runTest
            }
            ms += 6 * HOUR_MS
        }
        error("no open trade with a scheduled leg ahead")
    }

    @Test
    fun forceEntryAndExit() = runTest {
        val demo = demoAt(t0)
        val openPairs = demo.status().map { it.pair }.toSet()
        val free = DemoMarket.pairs.map { it.symbol }.first { it !in openPairs }
        demo.forceEnter(ForceEnterPayload(pair = free))
        val entered = demo.status().single { it.pair == free }
        assertTrue(entered.tradeId >= DemoFreqTrade.MANUAL_ID_START)

        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = free)) }
        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = "NOPE/USDT")) }

        val closedBefore = demo.trades(1, 0).totalTrades
        demo.forceExit(ForceExitPayload(tradeId = entered.tradeId.toString()))
        assertTrue(demo.status().none { it.tradeId == entered.tradeId })
        assertEquals(closedBefore + 1, demo.trades(1, 0).totalTrades)
        assertEquals("force_exit", demo.trade(entered.tradeId).exitReason)

        demo.forceExit(ForceExitPayload(tradeId = "all"))
        assertTrue(demo.status().isEmpty())
    }

    @Test
    fun stoppedBotRefusesEntries() = runTest {
        val demo = demoAt(t0)
        demo.stop()
        assertEquals("stopped", demo.config().state)
        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = "BTC/USDT")) }
        demo.start()
        assertEquals("running", demo.config().state)
    }

    @Test
    fun pauseStopsEntriesUntilStart() = runTest {
        val demo = demoAt(t0)
        demo.stopBuy()
        assertEquals("paused", demo.config().state)
        assertFailsWith<BotApiException> { demo.forceEnter(ForceEnterPayload(pair = "BTC/USDT")) }
        demo.start()
        assertEquals("running", demo.config().state)
    }

    @Test
    fun pausingAStoppedBotStartsItPaused() = runTest {
        val demo = demoAt(t0)
        demo.stop()
        demo.stopBuy()
        assertEquals("paused", demo.config().state)
        demo.stop()
        assertEquals("stopped", demo.config().state)
    }

    @Test
    fun manualLocksListUntilTheyEndOrAreDeleted() = runTest {
        val demo = demoAt(t0)
        val before = demo.locks().locks.size
        val until = Instant.fromEpochMilliseconds(t0 + 3_600_000).toString()
        val added = demo.addLocks(listOf(LockPayloadDto(pair = "ETH/USDT", until = until, reason = "news")))
        assertEquals(before + 1, added.locks.size)
        val lock = added.locks.single { it.reason == "news" }
        assertEquals(t0 + 3_600_000, lock.lockEndTimestamp)
        assertEquals(before, demoAt(t0).locks().locks.size) // a new instance has none
        assertEquals(before, demo.deleteLock(lock.id).locks.size)
        assertFailsWith<BotApiException> {
            demo.addLocks(listOf(LockPayloadDto(pair = "NOPE/USDT", until = until)))
        }
    }

    @Test
    fun candlesAndWalletHistoryParse() = runTest {
        val demo = demoAt(t0)
        val dto = demo.pairCandles("ETH/USDT", 200, null)
        val candles = dto.toCandles()
        assertEquals(200, candles.size)
        assertTrue(candles.all { it.low <= minOf(it.open, it.close) && it.high >= maxOf(it.open, it.close) })
        assertEquals(t0 / HOUR_MS * HOUR_MS, candles.last().timestamp)
        val indicators = dto.toIndicatorData()
        assertTrue(indicators.getValue("ema20").all { it != null })
        assertTrue(indicators.getValue("rsi").all { it != null && it in 0.0..100.0 })

        val filtered = demo.pairCandles("ETH/USDT", 50, listOf("rsi"))
        assertTrue("rsi" in filtered.columns && "ema20" !in filtered.columns)
        assertTrue("ema20" in filtered.allColumns)

        val history = demo.historicBalance().toWalletHistory("USDT")
        assertTrue(history.points.size > 700)
    }

    @Test
    fun theDemoUrlNeverReachesTheNetwork() = runTest {
        var requests = 0
        val client = HttpClient(MockEngine { requests++; error("network used for ${it.url}") })
        val api = FreqTradeApi(client)
        val url = DemoBot.API_URL
        api.testConnection(url, DemoBot.USERNAME, DemoBot.PASSWORD)
        api.getStatus(url, "", "")
        api.getTrades(url, "", "", 10, 0)
        api.getAllProfit(url, "", "")
        api.getBalance(url, "", "")
        api.getPairCandles(url, "", "", "BTC/USDT", "1h", 100, listOf("rsi"), usePost = true)
        api.getPlotConfig(url, "", "")
        api.getLogs(url, "", "", 50)
        assertTrue(api.getStrategy(url, "", "", "DemoStrategy").params.orEmpty().isNotEmpty())
        assertEquals(0, requests)
        assertEquals(DemoFreqTrade.API_VERSION, api.getConfig(url, "", "").apiVersionRaw)
    }
}
