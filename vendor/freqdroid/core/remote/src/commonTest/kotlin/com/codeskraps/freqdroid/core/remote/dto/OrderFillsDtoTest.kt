package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.OrderKind
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OrderFillsDtoTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    // A ladder trade from /status, shaped like sats' WLFI trade: two filled entries, the next
    // step resting, a partly filled order and a stoploss order on the exchange.
    private val status = """
        [{
          "trade_id": 21, "pair": "WLFI/USDC:USDC", "is_open": true, "is_short": false,
          "open_date": "2026-12-01 18:00:00", "open_rate": 0.014377, "stake_amount": 31.7,
          "amount": 2205.0, "current_rate": 0.014256, "has_open_orders": true,
          "orders": [
            {"order_id": "a", "ft_order_side": "buy", "status": "closed", "is_open": false,
             "amount": 1038.0, "filled": 1038.0, "remaining": 0.0, "safe_price": 0.0145,
             "order_type": "limit", "order_timestamp": 1000, "order_filled_timestamp": 1500,
             "ft_order_tag": "ladder"},
            {"order_id": "b", "ft_order_side": "buy", "status": "closed", "is_open": false,
             "amount": 1167.0, "filled": 1167.0, "remaining": 0.0, "safe_price": 0.0143,
             "order_timestamp": 2000, "ft_order_tag": "add1"},
            {"order_id": "c", "ft_order_side": "buy", "status": "open", "is_open": true,
             "amount": 1648.0, "filled": 0.0, "remaining": 1648.0, "safe_price": 0.014192,
             "order_type": "limit", "order_timestamp": 3000, "ft_order_tag": "add2"},
            {"order_id": "d", "ft_order_side": "sell", "status": "open", "is_open": true,
             "amount": 100.0, "filled": 40.0, "remaining": 60.0, "safe_price": 0.0152,
             "order_type": "limit", "order_timestamp": 4000},
            {"order_id": "s", "ft_order_side": "stoploss", "status": "open", "is_open": true,
             "amount": 2205.0, "filled": 0.0, "remaining": 2205.0, "safe_price": 0.012}
          ]
        }]
    """.trimIndent()

    private val dto get() = json.decodeFromString(ListSerializer(TradeDto.serializer()), status).single()

    @Test
    fun fillsAreTheExecutedPartOfEachOrder() {
        val fills = dto.fillsToDomain(botId = 1)
        assertEquals(listOf("a", "b", "d"), fills.map { it.orderId })
        assertEquals(listOf(1038.0, 1167.0, 40.0), fills.map { it.amount })
        // The fill time when the bot gives it, else the order time.
        assertEquals(listOf(1500L, 2000L, 4000L), fills.map { it.orderTimestamp })
    }

    @Test
    fun openOrdersLeaveOutStoplossAndCarryWhatsLeft() {
        val orders = dto.toDomain(botId = 1).openOrders
        assertEquals(listOf("c", "d"), orders.map { it.orderId })
        assertEquals(listOf(1648.0, 60.0), orders.map { it.remaining })
        assertTrue(orders[0].isEntry)
        assertEquals(false, orders[1].isEntry)
        assertEquals(0.014256, orders[0].currentRate)
        assertEquals("add2", orders[0].orderTag)
    }

    @Test
    fun openOrdersSayWhatTheyWillDo() {
        fun kinds(amount: Double, orders: String) = json.decodeFromString(
            TradeDto.serializer(),
            """{"trade_id": 1, "pair": "X/USDT", "is_open": true, "is_short": true, "open_date": "2026-01-01 00:00:00",
                "open_rate": 100.0, "stake_amount": 10.0, "amount": $amount, "orders": [$orders]}"""
        ).toDomain(1).openOrders.map { it.kind }
        fun order(id: String, side: String, amount: Double, filled: Double, open: Boolean) =
            """{"order_id": "$id", "ft_order_side": "$side", "is_open": $open, "amount": $amount,
                "filled": $filled, "safe_price": 100.0}"""

        val entered = order("a", "sell", 10.0, 10.0, open = false)
        assertEquals(listOf(OrderKind.ENTRY), kinds(0.0, order("a", "sell", 10.0, 0.0, open = true)))
        // The rest of a first entry that has partly filled is still the entry.
        assertEquals(listOf(OrderKind.ENTRY), kinds(4.0, order("a", "sell", 10.0, 4.0, open = true)))
        assertEquals(listOf(OrderKind.ADD), kinds(10.0, entered + "," + order("b", "sell", 5.0, 0.0, open = true)))
        assertEquals(listOf(OrderKind.TRIM), kinds(10.0, entered + "," + order("b", "buy", 5.0, 0.0, open = true)))
        // An exit of everything, half of it done.
        assertEquals(listOf(OrderKind.EXIT), kinds(10.0, entered + "," + order("b", "buy", 10.0, 5.0, open = true)))
    }

    @Test
    fun oldBotsWithoutFilledCountClosedOrdersAsFilled() {
        val old = """
            [{"trade_id": 1, "pair": "BTC/USDT", "is_open": false, "open_date": "2026-01-01 00:00:00",
              "open_rate": 100.0, "stake_amount": 10.0, "amount": 0.1,
              "orders": [
                {"order_id": "x", "ft_order_side": "buy", "is_open": false, "amount": 0.1, "safe_price": 100.0},
                {"order_id": "y", "ft_order_side": "sell", "is_open": true, "amount": 0.1, "safe_price": 110.0}
              ]}]
        """.trimIndent()
        val fills = json.decodeFromString(ListSerializer(TradeDto.serializer()), old).single().fillsToDomain(1)
        assertEquals(listOf("x"), fills.map { it.orderId })
    }

    @Test
    fun closedTradeHasNoOpenOrders() {
        val closed = status.replace("\"is_open\": true, \"is_short\"", "\"is_open\": false, \"is_short\"")
        val trade = json.decodeFromString(ListSerializer(TradeDto.serializer()), closed).single().toDomain(1)
        assertTrue(trade.openOrders.isEmpty())
    }
}
