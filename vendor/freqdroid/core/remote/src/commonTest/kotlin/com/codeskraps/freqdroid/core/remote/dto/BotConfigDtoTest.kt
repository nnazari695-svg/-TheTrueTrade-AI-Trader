package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.BotApiVersion
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotConfigDtoTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    // Trimmed /api/v1/show_config from a 2026.9 bot (ShowConfig in api_schemas.py).
    private val showConfig = """
        {
          "version": "2026.9", "strategy_version": null, "api_version": 2.5,
          "dry_run": true, "trading_mode": "futures", "margin_mode": "isolated",
          "short_allowed": true, "stake_currency": "USDT", "stake_amount": "unlimited",
          "stake_currency_decimals": 3, "max_open_trades": 3, "timeframe": "5m",
          "state": "running", "bot_name": "freqtrade", "runmode": "dry_run"
        }
    """.trimIndent()

    @Test
    fun apiVersionFloatIsReadAsHundredths() {
        val config = json.decodeFromString(BotConfigDto.serializer(), showConfig)
        assertEquals(BotApiVersion(2, 50), config.apiVersion)
        assertTrue(config.apiVersion!!.supports(ApiFeature.HISTORIC_BALANCE))
    }

    @Test
    fun olderBotIsGated() {
        val config = json.decodeFromString(
            BotConfigDto.serializer(),
            showConfig.replace("\"api_version\": 2.5", "\"api_version\": 2.43")
        )
        assertEquals(BotApiVersion(2, 43), config.apiVersion)
        assertFalse(config.apiVersion!!.supports(ApiFeature.HISTORIC_BALANCE))
        assertTrue(config.apiVersion!!.supports(ApiFeature.PAIR_CANDLES_POST))
    }

    @Test
    fun demoTradingIsReadAndDefaultsToFalse() {
        // show_config sends exchange.demo_trading as "demo_trading"; older bots leave it out.
        val demo = json.decodeFromString(
            BotConfigDto.serializer(),
            showConfig.replace("\"dry_run\": true", "\"dry_run\": false, \"demo_trading\": true")
        )
        assertTrue(demo.demoTrading)
        assertFalse(json.decodeFromString(BotConfigDto.serializer(), showConfig).demoTrading)
    }

    @Test
    fun missingApiVersionIsNull() {
        val config = json.decodeFromString(BotConfigDto.serializer(), """{"dry_run": false}""")
        assertNull(config.apiVersion)
    }

    @Test
    fun pairCandlesPostBodyMatchesUpstreamRequest() {
        val body = Json.encodeToString(
            PairCandlesRequest(pair = "BTC/USDT", timeframe = "5m", limit = 500, columns = listOf("rsi", "ema_20"))
        )
        val obj = Json.parseToJsonElement(body).jsonObject
        assertEquals("BTC/USDT", obj["pair"]!!.jsonPrimitive.content)
        assertEquals("5m", obj["timeframe"]!!.jsonPrimitive.content)
        assertEquals("500", obj["limit"]!!.jsonPrimitive.content)
        assertEquals("[\"rsi\",\"ema_20\"]", obj["columns"].toString())
    }

    @Test
    fun availableColumnsComeFromAllColumnsWhenFiltered() {
        // POST /pair_candles with columns=["rsi"]: `columns` is the filtered set, `all_columns`
        // still lists everything the strategy computes.
        val dto = json.decodeFromString(
            PairCandlesDto.serializer(),
            """
            {"pair": "BTC/USDT", "timeframe": "5m",
             "columns": ["date", "open", "high", "low", "close", "volume", "rsi"],
             "all_columns": ["date", "open", "high", "low", "close", "volume", "rsi", "ema_20", "macd"],
             "data": [], "length": 0}
            """.trimIndent()
        )
        assertEquals(listOf("rsi", "ema_20", "macd"), dto.toAvailableColumns().filter { it in setOf("rsi", "ema_20", "macd") })
        assertTrue("ema_20" in dto.toAvailableColumns())
        assertEquals(listOf("rsi"), dto.toIndicatorData().keys.toList())
    }

    @Test
    fun addLimitIsANumberOrNone() {
        fun limit(field: String) = json.decodeFromString(
            BotConfigDto.serializer(), """{"dry_run": true$field}"""
        ).maxEntryPositionAdjustment
        assertEquals(3, limit(""", "max_entry_position_adjustment": 3"""))
        assertEquals(-1, limit(""", "max_entry_position_adjustment": -1"""))
        assertEquals(-1, limit(""", "max_entry_position_adjustment": -1.0"""))
        assertNull(limit(""))
    }
}
