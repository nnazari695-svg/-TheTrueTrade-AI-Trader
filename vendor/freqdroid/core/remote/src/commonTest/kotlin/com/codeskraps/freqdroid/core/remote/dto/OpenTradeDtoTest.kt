package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenTradeDtoTest {

    // Same settings as the app's HttpClient (RemoteModule).
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    // Trimmed /api/v1/status entry: OpenTradeSchema fields from api_schemas.py.
    private val status = """
        [{
          "trade_id": 7, "pair": "ETH/USDT:USDT", "is_open": true, "is_short": true,
          "open_date": "2026-10-27 08:00:00", "open_rate": 2500.0, "close_rate": null,
          "stake_amount": 50.0, "amount": 0.2, "leverage": 10.0,
          "profit_ratio": 0.031, "profit_abs": 1.55,
          "has_open_orders": true, "orders": [],
          "current_rate": 2461.25, "total_profit_abs": 2.05, "total_profit_fiat": null,
          "total_profit_ratio": 0.041,
          "stoploss_current_dist": 61.0, "stoploss_current_dist_pct": 2.48,
          "stoploss_current_dist_ratio": 0.0248
        }]
    """.trimIndent()

    private fun decodeStatus(body: String) =
        json.decodeFromString(ListSerializer(TradeDto.serializer()), body)

    @Test
    fun liveFieldsAreParsed() {
        val trade = decodeStatus(status).single().toDomain(botId = 3)
        assertEquals(2461.25, trade.currentRate)
        assertEquals(2.05, trade.totalProfitAbs)
        assertEquals(0.041, trade.totalProfitRatio)
        assertEquals(0.0248, trade.stoplossCurrentDistRatio)
        assertTrue(trade.hasOpenOrders)
        assertEquals(2461.25, trade.displayRate)
    }

    @Test
    fun missingRateFallsBackToOpenRate() {
        // Rate lookup failed upstream (NaN, serialised as null), pre-2.25 bot without totals.
        val trade = decodeStatus(
            status.replace("\"current_rate\": 2461.25", "\"current_rate\": null")
                .replace("\"total_profit_abs\": 2.05, ", "")
        ).single().toDomain(botId = 3)
        assertNull(trade.currentRate)
        assertNull(trade.totalProfitAbs)
        assertEquals(2500.0, trade.displayRate)
    }

    @Test
    fun closedTradesFromTradesCarryNoLiveFields() {
        // /trades rows are TradeSchema: no current_rate, close_rate set.
        val closed = json.decodeFromString(
            TradeDto.serializer(),
            """
            {"trade_id": 5, "pair": "BTC/USDT", "is_open": false, "open_date": "2026-10-01 00:00:00",
             "close_date": "2026-10-02 00:00:00", "open_rate": 60000.0, "close_rate": 61000.0,
             "stake_amount": 100.0, "amount": 0.001, "has_open_orders": false}
            """.trimIndent()
        ).toDomain(botId = 1)
        assertNull(closed.currentRate)
        assertFalse(closed.hasOpenOrders)
        assertEquals(61000.0, closed.displayRate)
    }

    @Test
    fun tradeDetailHasOpenOrderFromFlagOrOrders() {
        val base = """
            {"trade_id": 9, "pair": "SOL/USDT", "is_open": true, "open_date": "2026-10-27 08:00:00",
             "stake_amount": 20.0, "amount": 0.1, "open_rate": 200.0, "current_rate": 201.5,
             FLAG
             "orders": [
               {"order_id": "e", "ft_order_side": "buy", "amount": 0.1, "safe_price": 200.0, "is_open": false},
               {"order_id": "s", "ft_order_side": "stoploss", "amount": 0.1, "safe_price": 180.0, "is_open": true}
               EXTRA
             ]}
        """.trimIndent()
        fun detail(flag: String, extraOrder: String) = json.decodeFromString(
            TradeDetailDto.serializer(),
            base.replace("FLAG", flag).replace("EXTRA", extraOrder)
        ).toDomain()

        assertTrue(detail("\"has_open_orders\": true,", "").hasOpenOrders)
        // An on-exchange stoploss alone isn't a cancellable open order.
        assertFalse(detail("\"has_open_orders\": false,", "").hasOpenOrders)
        // Bots without has_open_orders: fall back to the orders' own flags.
        assertTrue(
            detail(
                "",
                """, {"order_id": "x", "ft_order_side": "sell", "amount": 0.1, "safe_price": 210.0, "is_open": true}"""
            ).hasOpenOrders
        )
        assertEquals(201.5, detail("", "").currentRate)
    }
}
