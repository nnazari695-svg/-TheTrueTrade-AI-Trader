package com.codeskraps.freqdroid.feature.dashboard.pairs

import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.sort.ListSort
import com.codeskraps.freqdroid.feature.common.sort.OrderSortField
import com.codeskraps.freqdroid.feature.common.sort.PositionSortField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PairRowsTest {

    private val botA = PairBot(1, "A")
    private val botB = PairBot(2, "B")

    private fun trade(
        botId: Long, id: Int, pair: String, stake: Double = 100.0, profitAbs: Double = 1.0, amount: Double = 1.0,
        currentRate: Double? = null
    ) = Trade(
        botId = botId, tradeId = id, pair = pair, stakeAmount = stake, amount = amount,
        openDate = "2026-12-01 10:00:00", closeDate = null, openRate = 1.0, closeRate = null,
        profitAbs = profitAbs, profitRatio = profitAbs / stake, isOpen = true, leverage = null,
        isShort = false, enterTag = null, exitReason = null, currentRate = currentRate
    )

    private val pairs = listOf(
        BotPairs(botA, whitelist = listOf("ETH/USDT", "BTC/USDT"), locks = emptyList(), loaded = true),
        BotPairs(
            botB, whitelist = listOf("BTC/USDT", "SOL/USDT"),
            locks = listOf(PairLock(1, "SOL/USDT", "2026-12-03", "stoploss", "*", active = true)),
            loaded = true
        )
    )

    @Test
    fun positionsAndWaitingEntriesFollowTheBotScreensSorts() {
        val open = listOf(
            trade(1, 1, "ETH/USDT", profitAbs = 5.0),
            trade(2, 2, "BTC/USDT", profitAbs = -3.0),
            trade(1, 3, "XRP/USDT", profitAbs = 9.0),
            trade(1, 4, "SOL/USDT", amount = 0.0, currentRate = 1.01),
            trade(2, 5, "ADA/USDT", amount = 0.0, currentRate = 1.2),
        )
        val rows = buildPairRows(
            pairs, open, botId = null, query = "",
            positionSort = ListSort(PositionSortField.PROFIT, descending = true),
            orderSort = ListSort(OrderSortField.PAIR, descending = false)
        )
        assertEquals(
            listOf("1:XRP/USDT", "1:ETH/USDT", "2:BTC/USDT", "2:ADA/USDT", "1:SOL/USDT"),
            rows.take(5).map { it.key }
        )
    }

    @Test
    fun allBotsGiveOneRowPerBotAndPair() {
        val rows = buildPairRows(pairs, emptyList(), botId = null, query = "")
        assertEquals(
            listOf("1:BTC/USDT", "2:BTC/USDT", "1:ETH/USDT", "2:SOL/USDT"),
            rows.map { it.key }
        )
        assertTrue(rows.single { it.pair == "SOL/USDT" }.isLocked)
    }

    @Test
    fun aBotsTradesStayOnItsOwnRow() {
        val open = listOf(trade(2, 8, "BTC/USDT", profitAbs = 3.0))
        val rows = buildPairRows(pairs, open, botId = null, query = "")
        assertEquals("2:BTC/USDT", rows.first().key)
        assertEquals(3.0, rows.first().profitAbs)
        assertFalse(rows.single { it.key == "1:BTC/USDT" }.hasOpenTrade)
    }

    @Test
    fun oneBotShowsOnlyItsPairsAndTrades() {
        val open = listOf(trade(1, 7, "BTC/USDT"), trade(2, 8, "BTC/USDT"))
        val rows = buildPairRows(pairs, open, botId = 2, query = "")
        assertEquals(listOf("BTC/USDT", "SOL/USDT"), rows.map { it.pair })
        assertEquals(listOf(8), rows.first().openTrades.map { it.tradeId })
    }

    @Test
    fun openTradesComeFirstEvenOffTheWhitelist() {
        val open = listOf(trade(1, 7, "XRP/USDT"))
        val rows = buildPairRows(pairs, open, botId = null, query = "")
        assertEquals("XRP/USDT", rows.first().pair)
        assertTrue(rows.first().hasOpenTrade)
        assertFalse(rows[1].hasOpenTrade)
    }

    @Test
    fun positionsThenPairsWithOnlyAnOpenOrderThenTheRest() {
        // ADA has only an entry order waiting to fill; SOL a position.
        val open = listOf(trade(1, 7, "ADA/USDT", amount = 0.0), trade(2, 8, "SOL/USDT"))
        val rows = buildPairRows(pairs, open, botId = null, query = "")
        assertEquals(
            listOf("2:SOL/USDT", "1:ADA/USDT", "1:BTC/USDT", "2:BTC/USDT", "1:ETH/USDT"),
            rows.map { it.key }
        )
    }

    @Test
    fun waitingEntriesShowHowFarToFillAndSortClosestFirst() {
        // Entry orders at 1.0 (openRate): ETH's price is 10% above it, BTC's 2%, SOL's has no live rate yet.
        val open = listOf(
            trade(1, 7, "ETH/USDT", amount = 0.0, currentRate = 1.1),
            trade(1, 8, "BTC/USDT", amount = 0.0, currentRate = 1.02),
            trade(2, 9, "SOL/USDT", amount = 0.0),
            trade(2, 10, "BTC/USDT", currentRate = 1.5),
        )
        val rows = buildPairRows(pairs, open, botId = null, query = "")
        assertEquals(listOf("2:BTC/USDT", "1:BTC/USDT", "1:ETH/USDT", "2:SOL/USDT"), rows.map { it.key })
        assertEquals(1.0 / 1.02 - 1.0, rows[1].distanceToFill!!, 1e-12)
        // A position shows its profit, not a distance; an order without a live rate has none.
        assertNull(rows[0].distanceToFill)
        assertNull(rows[3].distanceToFill)
    }

    @Test
    fun aPositionShowsItsClosestRestingOrderWithoutMoving() {
        fun order(side: String, price: Double) = OpenOrder(
            botId = 1, tradeId = 7, pair = "ETH/USDT", isShort = false, orderId = side + price, side = side,
            orderType = "limit", remaining = 1.0, price = price, orderTimestamp = null, orderTag = null,
            currentRate = 2.0
        )
        // ETH holds a position with a DCA add 5% below and a limit exit 2% above: the exit is closer.
        val eth = trade(1, 7, "ETH/USDT", currentRate = 2.0)
            .copy(openOrders = listOf(order("buy", 1.9), order("sell", 2.04)))
        val rows = buildPairRows(pairs, listOf(eth, trade(2, 8, "BTC/USDT")), botId = null, query = "")
        // Positions stay A to Z: BTC before ETH although only ETH has an order.
        assertEquals(listOf("2:BTC/USDT", "1:ETH/USDT"), rows.take(2).map { it.key })
        val ethRow = rows[1]
        assertEquals("sell", ethRow.closestOrder!!.side)
        assertEquals(0.02, ethRow.distanceToFill!!, 1e-12)
    }

    @Test
    fun lockedPairsWithNoOpenTradeGoLast() {
        val locked = listOf(
            BotPairs(
                botA, whitelist = listOf("ADA/USDT", "BTC/USDT", "ETH/USDT"),
                locks = listOf(
                    PairLock(1, "ADA/USDT", "2026-12-03", "stoploss", "*", active = true),
                    PairLock(2, "ETH/USDT", "2026-12-03", "stoploss", "*", active = true)
                ),
                loaded = true
            )
        )
        // ETH is locked but holds a position, so it stays on top.
        val rows = buildPairRows(locked, listOf(trade(1, 7, "ETH/USDT")), botId = null, query = "")
        assertEquals(listOf("ETH/USDT", "BTC/USDT", "ADA/USDT"), rows.map { it.pair })
    }

    @Test
    fun searchIgnoresCaseAndSeparators() {
        assertEquals(listOf("BTC/USDT", "BTC/USDT"), buildPairRows(pairs, emptyList(), null, "btcusdt").map { it.pair })
        assertEquals(listOf("SOL/USDT"), buildPairRows(pairs, emptyList(), null, " sol ").map { it.pair })
        assertEquals(emptyList(), buildPairRows(pairs, emptyList(), null, "doge"))
    }

    @Test
    fun severalTradesShowProfitOverTheirStake() {
        val open = listOf(
            trade(1, 7, "BTC/USDT", stake = 100.0, profitAbs = 10.0),
            trade(1, 8, "BTC/USDT", stake = 300.0, profitAbs = -2.0)
        )
        val row = buildPairRows(pairs, open, null, "").first()
        assertEquals(8.0, row.profitAbs)
        assertEquals(2.0, row.profitPct, 1e-9)
    }

    @Test
    fun anOpenTradesLiveRateBeatsTheCandlePrice() {
        val open = listOf(trade(1, 7, "BTC/USDT").copy(currentRate = 101.0))
        val prices = mapOf(1L to mapOf("BTC/USDT" to 99.0, "ETH/USDT" to 5.0), 2L to mapOf("BTC/USDT" to 98.0))
        val rows = buildPairRows(pairs, open, null, "", prices)
        assertEquals(101.0, rows.single { it.key == "1:BTC/USDT" }.price)
        assertEquals(98.0, rows.single { it.key == "2:BTC/USDT" }.price)
        assertEquals(5.0, rows.single { it.key == "1:ETH/USDT" }.price)
        assertEquals(null, rows.single { it.key == "2:SOL/USDT" }.price)
    }

    @Test
    fun botInitialsFromWordsCapitalsOrFirstLetters() {
        assertEquals("DB", botInitials("Demo bot"))
        assertEquals("TB", botInitials("TestBot"))
        assertEquals("BI", botInitials("binance"))
        assertEquals("K2", botInitials("kraken-2"))
        assertEquals("S1", botInitials("Spot1"))
        assertEquals("?", botInitials("  "))
    }
}
