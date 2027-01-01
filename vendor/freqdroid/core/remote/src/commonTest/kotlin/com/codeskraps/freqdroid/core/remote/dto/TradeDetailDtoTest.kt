package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TradeDetailDtoTest {

    private val json = Json { ignoreUnknownKeys = true }

    // Trimmed /api/v1/trade/{id} response, field names as in FreqTrade's api_schemas.py.
    private val response = """
        {
          "trade_id": 42, "pair": "BTC/USDT", "is_open": true,
          "open_date": "2026-10-01 12:00:00", "open_timestamp": 1759320000000,
          "close_timestamp": null,
          "stake_amount": 100.0, "amount": 0.001, "open_rate": 97000.0,
          "orders": [
            {"order_id": "a", "ft_order_side": "buy", "amount": 0.001, "safe_price": 97000.0,
             "order_timestamp": 1759320000000, "is_open": false, "ft_is_entry": true},
            {"order_id": "b", "ft_order_side": "sell", "amount": 0.001, "safe_price": 99000.0,
             "order_timestamp": 1759330000000, "is_open": true, "ft_is_entry": false}
          ]
        }
    """.trimIndent()

    @Test
    fun orderOpenStateComesFromIsOpen() {
        val detail = json.decodeFromString(TradeDetailDto.serializer(), response).toDomain()
        assertFalse(detail.orders[0].isOpen)
        assertTrue(detail.orders[1].isOpen)
    }

    @Test
    fun tradeTimestampsUseUpstreamNames() {
        val detail = json.decodeFromString(TradeDetailDto.serializer(), response).toDomain()
        assertEquals(1759320000000, detail.openDateTimestamp)
        assertEquals(null, detail.closeDateTimestamp)
    }
}
