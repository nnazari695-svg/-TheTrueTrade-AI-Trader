package com.codeskraps.freqdroid.domain.chart

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartCandlesTest {

    private fun candle(prefix: String, suffix: String) = listOf("date", "open", "high", "low", "close", "volume").map { prefix + it + suffix }

    /** What testBot's Informative strategy has. */
    private val columns = candle("", "") + listOf("ema20", "rsi", "enter_long", "__date_ts") +
        candle("", "_1h") + listOf("rsi_1h", "ema20_1h") +
        candle("btc_usdt_", "_1h") + "btc_usdt_rsi_1h" + candle("ETH-", "@15m") +
        listOf("ha_open", "ha_high", "ha_low", "ha_close", "funding_rate_1h", "date_only")

    @Test
    fun groupsAreFoundWhateverTheyAreCalled() {
        assertEquals(
            setOf(ColumnGroup("", "_1h"), ColumnGroup("btc_usdt_", "_1h"), ColumnGroup("ETH-", "@15m")),
            columnGroups(columns).toSet(), "Heikin-Ashi's have no date"
        )
    }

    @Test
    fun anIndicatorIsOfOneGroup() {
        assertEquals(mapOf("rsi" to "rsi_1h", "ema20" to "ema20_1h", "funding_rate" to "funding_rate_1h"), indicatorsOf(ColumnGroup("", "_1h"), columns))
        assertEquals(mapOf("rsi" to "btc_usdt_rsi_1h"), indicatorsOf(ColumnGroup("btc_usdt_", "_1h"), columns))
        assertEquals(emptyMap(), indicatorsOf(ColumnGroup("ETH-", "@15m"), columns))
    }

    @Test
    fun aNameSaysItsPairAndTimeframe() {
        assertEquals(GroupName("1h", emptyList()), ColumnGroup("", "_1h").name())
        assertEquals("BTC/USDT", ColumnGroup("btc_usdt_", "_1h").name().pair)
        assertEquals(GroupName("15m", listOf("ETH")), ColumnGroup("ETH-", "@15m").name())
        assertEquals(GroupName("4h", listOf("BTC")), ColumnGroup("", "_btc_4h").name())
        assertEquals(GroupName(null, listOf("TREND")), ColumnGroup("trend_", "").name())
    }

    @Test
    fun aBacktestListsItsPairThenTheStrategysThenTheRest() {
        val stored = listOf("SOL", "ETH", "BTC", "ADA").flatMap { base -> listOf("1h", "5m", "15m").map { "$base/USDT:USDT" to it } }
        val menu = chartCandles(stored, "SOL/USDT:USDT", "5m", columns)
        assertEquals(
            listOf("SOL 15m", "SOL 1h", "BTC 5m", "BTC 15m", "BTC 1h", "ETH 5m", "ETH 15m", "ETH 1h", "ADA 5m", "ADA 15m", "ADA 1h"),
            menu.map { it.pair.substringBefore('/') + " " + it.timeframe }
        )
        assertEquals(listOf("SOL 1h", "BTC 1h", "ETH 15m"), menu.filter { it.isStrategys }.map { it.pair.substringBefore('/') + " " + it.timeframe })
        assertEquals(listOf(true, true, false), menu.take(3).map { it.isOwnPair })
    }
}
