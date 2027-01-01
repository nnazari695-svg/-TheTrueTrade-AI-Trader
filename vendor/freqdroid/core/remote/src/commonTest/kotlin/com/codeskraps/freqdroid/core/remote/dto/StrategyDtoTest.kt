package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.BotApiVersion
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StrategyDtoTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    // /api/v1/strategy/{name} as StrategyResponse in api_schemas.py (API 2.47+), code trimmed.
    private val response = """
        {
          "strategy": "SampleStrategy", "timeframe": "5m", "code": "class SampleStrategy(IStrategy): ...",
          "params": [
            {"param_type": "IntParameter", "name": "buy_rsi", "space": "buy", "load": true, "optimize": true,
             "value": 35, "low": 0, "high": 50},
            {"param_type": "RealParameter", "name": "sell_ratio", "space": "sell", "load": true, "optimize": true,
             "value": 0.0375, "low": 0.0, "high": 0.1},
            {"param_type": "DecimalParameter", "name": "buy_offset", "space": "buy", "load": true, "optimize": true,
             "value": 0.30000000000000004, "low": 0.1, "high": 0.9, "decimals": 3},
            {"param_type": "BooleanParameter", "name": "use_guard", "space": "protection", "load": true,
             "optimize": false, "value": true, "opt_range": [true, false]},
            {"param_type": "BooleanParameter", "name": "unset", "space": "protection", "load": true,
             "optimize": false, "value": null, "opt_range": [true, false]},
            {"param_type": "CategoricalParameter", "name": "buy_trigger", "space": "buy", "load": true,
             "optimize": true, "value": "bb_lower", "opt_range": ["bb_lower", "macd_cross"]}
          ]
        }
    """.trimIndent()

    @Test
    fun everyParameterTypeParsesToAShowableValue() {
        val params = json.decodeFromString<StrategyDto>(response).toStrategyParameters()
        assertEquals("SampleStrategy", params.strategy)
        val byName = params.params.associate { it.name to it.value }
        assertEquals("35", byName["buy_rsi"])
        assertEquals("0.0375", byName["sell_ratio"])
        assertEquals("0.300", byName["buy_offset"])
        assertEquals("true", byName["use_guard"])
        assertEquals("–", byName["unset"])
        assertEquals("bb_lower", byName["buy_trigger"])
    }

    @Test
    fun groupedBySpaceAlphabeticallyAsFreqUI() {
        val params = json.decodeFromString<StrategyDto>(response).toStrategyParameters()
        val groups = params.bySpace
        assertEquals(listOf("buy", "protection", "sell"), groups.map { it.first })
        assertEquals(listOf("buy_offset", "buy_rsi", "buy_trigger"), groups.first().second.map { it.name })
    }

    @Test
    fun aBotWithoutParamsGivesAnEmptyList() {
        val params = json.decodeFromString<StrategyDto>("""{"strategy": "Old", "code": ""}""").toStrategyParameters()
        assertTrue(params.params.isEmpty())
    }

    @Test
    fun formatDecimalRoundsWithoutScientificNotation() {
        assertEquals("0.0001", formatDecimal(0.0001, 4))
        assertEquals("-0.05", formatDecimal(-0.049999, 2))
        assertEquals("0.00", formatDecimal(-0.001, 2))
        assertEquals("3", formatDecimal(2.6, 0))
    }

    @Test
    fun strategyParametersNeedApi247() {
        assertFalse(BotApiVersion(2, 46).supports(ApiFeature.STRATEGY_PARAMETERS))
        assertTrue(BotApiVersion(2, 47).supports(ApiFeature.STRATEGY_PARAMETERS))
        assertTrue(BotApiVersion.fromApiFloat(2.5)!!.supports(ApiFeature.STRATEGY_PARAMETERS))
    }
}
