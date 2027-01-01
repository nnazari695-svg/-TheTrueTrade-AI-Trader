package com.codeskraps.freqdroid.feature.common.sort

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals

class ListSortTest {

    private fun trade(
        id: Int, pair: String, profit: Double = 1.0, open: String = "2026-12-01 10:00:00",
        close: String? = null, short: Boolean = false, exit: String? = null
    ) = Trade(
        botId = 1, tradeId = id, pair = pair, stakeAmount = 100.0, amount = 1.0, openDate = open,
        closeDate = close, openRate = 1.0, closeRate = null, profitAbs = profit, profitRatio = profit / 100,
        isOpen = close == null, leverage = null, isShort = short, enterTag = null, exitReason = exit
    )

    private fun order(id: Int, pair: String, price: Double, rate: Double?, ts: Long?, remaining: Double = 1.0) =
        OpenOrder(1, id, pair, false, "o$id", "buy", "limit", remaining, price, ts, null, rate)

    private fun fill(id: Int, pair: String, side: String, ts: Long, amount: Double = 1.0) =
        Fill(1, id, pair, false, "f$id", side, amount, 10.0, ts, null)

    @Test
    fun pickingTheSameFieldFlipsAnotherStartsItsOwnWay() {
        val sort = DefaultSorts.positions
        assertEquals(ListSort(PositionSortField.OPENED, true), sort.pick(PositionSortField.OPENED))
        assertEquals(ListSort(PositionSortField.PROFIT, true), sort.pick(PositionSortField.PROFIT))
        assertEquals(ListSort(PositionSortField.PAIR, false), sort.pick(PositionSortField.PAIR))
    }

    @Test
    fun encodesAndFallsBackOnUnknownText() {
        val sort = ListSort(ClosedSortField.DURATION, descending = false)
        assertEquals(sort, ListSort.decode(sort.encode(), DefaultSorts.closed))
        assertEquals(DefaultSorts.closed, ListSort.decode("", DefaultSorts.closed))
        assertEquals(DefaultSorts.closed, ListSort.decode("GONE:asc", DefaultSorts.closed))
    }

    @Test
    fun positionsByProfitAndOldestFirst() {
        val trades = listOf(
            trade(1, "B/USDT", profit = 2.0, open = "2026-12-02 10:00:00"),
            trade(2, "A/USDT", profit = 5.0, open = "2026-12-03 10:00:00"),
            trade(3, "C/USDT", profit = -1.0, open = "2026-12-01 10:00:00"),
        )
        assertEquals(listOf(2, 1, 3), trades.sortedPositions(ListSort(PositionSortField.PROFIT, true)).map { it.tradeId })
        assertEquals(listOf(3, 1, 2), trades.sortedPositions(DefaultSorts.positions).map { it.tradeId })
        assertEquals(listOf(2, 1, 3), trades.sortedPositions(ListSort(PositionSortField.PAIR, false)).map { it.tradeId })
        assertEquals(listOf(3, 2, 1), trades.sortedPositions(DefaultSorts.positions.pick(PositionSortField.ID)).map { it.tradeId })
    }

    @Test
    fun ordersWithoutALiveRateOrTimeGoLastEitherWay() {
        val orders = listOf(
            order(1, "A/USDT", price = 1.0, rate = 1.1, ts = 100),
            order(2, "B/USDT", price = 1.0, rate = null, ts = null),
            order(3, "C/USDT", price = 1.0, rate = 1.01, ts = 300),
        )
        assertEquals(listOf(3, 1, 2), orders.sortedOrders(DefaultSorts.orders).map { it.tradeId })
        assertEquals(listOf(1, 3, 2), orders.sortedOrders(ListSort(OrderSortField.CLOSEST, true)).map { it.tradeId })
        assertEquals(listOf(3, 1, 2), orders.sortedOrders(ListSort(OrderSortField.PLACED, true)).map { it.tradeId })
        assertEquals(listOf(1, 3, 2), orders.sortedOrders(ListSort(OrderSortField.PLACED, false)).map { it.tradeId })
    }

    @Test
    fun fillsFilteredByPairAndSide() {
        val fills = listOf(
            fill(1, "BTC/USDT", "buy", 100),
            fill(1, "BTC/USDT", "sell", 200),
            fill(2, "ETH/USDT", "buy", 300, amount = 5.0),
        )
        assertEquals(listOf(300L, 200L, 100L), fills.sortedFills(DefaultSorts.fills).map { it.orderTimestamp })
        assertEquals(listOf(200L), fills.sortedFills(DefaultSorts.fills, FillFilter("btcusdt", FillSide.EXITS)).map { it.orderTimestamp })
        assertEquals(listOf(300L), fills.sortedFills(ListSort(FillSortField.VALUE, true)).take(1).map { it.orderTimestamp })
    }

    @Test
    fun closedTradesFilteredAndByDuration() {
        val trades = listOf(
            trade(1, "BTC/USDT", profit = 3.0, open = "2026-12-01 10:00:00", close = "2026-12-01 12:00:00", exit = "roi"),
            trade(2, "BTC/USDT", profit = -2.0, open = "2026-12-01 10:00:00", close = "2026-12-03 10:00:00", short = true, exit = "stop_loss"),
            trade(3, "ETH/USDT", profit = 1.0, open = "2026-12-02 10:00:00", close = "2026-12-02 10:30:00", exit = "roi"),
        )
        assertEquals(listOf(2, 3, 1), trades.sortedClosed(DefaultSorts.closed).map { it.tradeId })
        assertEquals(listOf(2, 1, 3), trades.sortedClosed(ListSort(ClosedSortField.DURATION, true)).map { it.tradeId })
        assertEquals(listOf(1, 2, 3), trades.sortedClosed(ListSort(ClosedSortField.ID, false)).map { it.tradeId })
        assertEquals(listOf(3, 1), trades.sortedClosed(DefaultSorts.closed, ClosedTradeFilter(outcome = TradeOutcome.WINS)).map { it.tradeId })
        assertEquals(listOf(2), trades.sortedClosed(DefaultSorts.closed, ClosedTradeFilter(direction = TradeDirection.SHORT)).map { it.tradeId })
        assertEquals(listOf(1), trades.sortedClosed(DefaultSorts.closed, ClosedTradeFilter(pair = "btc", exitReason = "roi")).map { it.tradeId })
    }

    @Test
    fun storeKeepsSortsAcrossRestarts() {
        val settings = MapSettings()
        ListSortStore(settings).setPositions(ListSort(PositionSortField.STAKE, true))
        val again = ListSortStore(settings)
        assertEquals(ListSort(PositionSortField.STAKE, true), again.positions.value)
        assertEquals(DefaultSorts.orders, again.orders.value)
    }

    private class MapSettings : SettingsLocalDataSource {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = map[key] ?: default
        override fun putString(key: String, value: String) { map[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) {}
    }
}
