package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.core.remote.demo.DemoFreqTrade
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.ColumnGroup
import com.codeskraps.freqdroid.domain.model.Candle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val FIVE = 300_000L
private const val HOUR = 12 * FIVE

class InformativeCandlesTest {

    /** [rows] of 5m from [first] (in 5m), each a bit dearer than the last, with 1h ones merged as FreqTrade does. */
    private fun answer(
        rows: Int = 999, first: Int = 0, ffill: Boolean = true, price: (Int) -> Double = { 1_000.0 + it }, without: Set<Long> = emptySet(),
        groups: List<Pair<ColumnGroup, Double>> = listOf(ColumnGroup("", "_1h") to 0.0)
    ): PairCandlesDto {
        val names = listOf("date", "open", "high", "low", "close", "volume")
        val columns = names + "ha_open" + "ha_high" + "ha_low" + "ha_close" +
            groups.flatMap { (group, _) -> (names + "rsi").map(group::column) } + "__date_ts"
        val data = (first until first + rows).map { i ->
            fun five(at: Int) = listOf(price(at), price(at) + 2, price(at) - 1, price(at + 1), 10.0)
            // The 1h candle that closed with this one, or the last before it.
            val hour = (i + 1).floorDiv(12) - 1
            val closesHere = (i + 1) % 12 == 0
            val merged = groups.flatMap { (_, off) ->
                if ((!ffill && !closesHere) || hour.toLong() in without) List(7) { JsonNull } else {
                    val from = hour * 12
                    listOf<JsonElement>(JsonPrimitive(Instant.fromEpochMilliseconds(hour * HOUR).toString())) +
                        listOf(price(from), price(from + 11) + 2, price(from) - 1, price(from + 12), 120.0, 50.0 + hour % 10)
                            .mapIndexed { k, v -> JsonPrimitive(if (k < 4) v + off else v) }
                }
            }
            JsonArray(
                listOf<JsonElement>(JsonPrimitive("x")) + five(i).map(::JsonPrimitive) + List(4) { JsonPrimitive(1.0) } + merged + JsonPrimitive(i * FIVE)
            )
        }
        return PairCandlesDto("SOL/USDT", "5m", columns, columns, data, rows)
    }

    private val own = ChartCandles("SOL/USDT", "1h", isOwnPair = true, group = ColumnGroup("", "_1h"))

    @Test
    fun eachCandleIsWhereItOpened() {
        // From 00:00 to 83:15: the hour before the first row is there too, and the 84th isn't over.
        val result = answer().toInformativeCandles(own, listOf("rsi_1h"))
        assertEquals("1h", result.timeframe)
        assertEquals((1L..83L).map { it * HOUR }, result.candles.map { it.timestamp })
        assertEquals(Candle(HOUR, 1_012.0, 1_025.0, 1_011.0, 1_024.0, 120.0), result.candles.first())
        // Three 5m candles in: 83:00, 83:05 and 83:10.
        assertEquals(Candle(83 * HOUR, 1_996.0, 2_000.0, 1_995.0, 1_999.0, 30.0), result.candles.last())
        val rsi = result.indicatorData.getValue("rsi_1h")
        assertEquals(83, rsi.size)
        assertEquals(listOf(51.0, 52.0, null), listOf(rsi.first(), rsi[1], rsi.last()))
    }

    @Test
    fun theirNumberStaysAsTheHourGoesBy() {
        // Another number, and ChartLib would drop the user's pan.
        assertEquals(setOf(83), (0..24).map { answer(first = it).toInformativeCandles(own, emptyList()).candles.size }.toSet())
    }

    @Test
    fun withoutFillingUpItsTheSame() {
        val filled = answer().toInformativeCandles(own, listOf("rsi_1h"))
        assertEquals(filled, answer(ffill = false).toInformativeCandles(own, listOf("rsi_1h")))
    }

    @Test
    fun aHoleStaysAHole() {
        val hours = answer(without = setOf(40, 41)).toInformativeCandles(own, emptyList()).candles.map { it.timestamp / HOUR }
        assertTrue(40L !in hours && 41L !in hours && 39L in hours && 42L in hours)
        assertEquals(hours.sorted().distinct(), hours)
    }

    @Test
    fun anotherPairsEndWithTheLastOneOver() {
        val btc = ColumnGroup("btc_usdt_", "_1h")
        val dto = answer(groups = listOf(btc to 60_000.0))
        val of = dto.toInformatives("SOL/USDT").single()
        assertEquals(ChartCandles("BTC/USDT", "1h", isOwnPair = false, group = btc), of)
        assertEquals(82 * HOUR, dto.toInformativeCandles(of, emptyList()).candles.last().timestamp)
    }

    @Test
    fun theMenuHasEachOnceTheOwnPairsFirst() {
        val dto = answer(
            groups = listOf(ColumnGroup("sol_usdt_", "_1h") to 0.0, ColumnGroup("ETH-", "@1h") to 2_000.0, ColumnGroup("", "_1h") to 0.0)
        )
        assertEquals(
            listOf(own, ChartCandles("ETH", "1h", isOwnPair = false, group = ColumnGroup("ETH-", "@1h"))), dto.toInformatives("SOL/USDT")
        )
    }

    @Test
    fun aNameWithoutItsPairIsToldByThePrices() {
        assertEquals(listOf(ChartCandles("", "1h", isOwnPair = false, group = own.group)), answer(groups = listOf(own.group!! to 500.0)).toInformatives("SOL/USDT"))
        // Named wrong, or not at all: the dates say 1h.
        val trend = ColumnGroup("trend_", "")
        assertEquals("1h", answer(groups = listOf(trend to 0.0)).toInformatives("SOL/USDT").single().timeframe)
    }

    @Test
    fun aFewAreNoChart() {
        assertEquals(emptyList(), answer(rows = 290).toInformatives("SOL/USDT"))
        assertEquals(1, answer(rows = 300).toInformatives("SOL/USDT").size)
        assertEquals(emptyList(), PairCandlesDto("SOL/USDT", "5m").toInformatives("SOL/USDT"))
    }

    @Test
    fun aBotsOtherPairsAndLongerCandlesAreThereToo() {
        val menu = answer(groups = listOf(own.group!! to 0.0, ColumnGroup("btc_usdt_", "_1h") to 60_000.0))
            .toOtherCandles("SOL/USDT", listOf("BTC/USDT", "SOL/USDT", "ADA/USDT"))
        fun of(pair: String) = menu.filter { it.pair == pair }.map { it.timeframe }
        // 999 of 5m are 20 of 4h: too few.
        assertEquals(listOf("15m", "30m", "1h", "2h"), of("SOL/USDT"))
        assertEquals(listOf("5m", "15m", "30m", "1h", "2h"), of("BTC/USDT"))
        assertEquals(of("BTC/USDT"), of("ADA/USDT"))
        assertEquals(menu.distinctBy { it.pair to it.timeframe }, menu)
        // The strategy's own 1h have its indicators, so those are the ones listed.
        assertEquals(listOf("SOL/USDT", "BTC/USDT"), menu.filter { it.group != null }.map { it.pair })
        assertEquals(listOf("BTC/USDT" to "5m", "ADA/USDT" to "5m"), menu.filter { it.isAnalysed }.map { it.pair to it.timeframe })
    }

    @Test
    fun aStrategyThatMergesNothingHasThemToo() {
        val menu = answer(groups = emptyList()).toOtherCandles("SOL/USDT", listOf("SOL/USDT"))
        assertEquals(listOf("15m", "30m", "1h", "2h"), menu.map { it.timeframe })
        assertTrue(menu.all { it.isOwnPair && !it.isStrategys })
        // A new bot, with too few of any.
        assertEquals(emptyList(), answer(rows = 60, groups = emptyList()).toOtherCandles("SOL/USDT", listOf("SOL/USDT")))
    }

    @Test
    fun longerCandlesAreMadeOfThePairsOwn() {
        // The same as the strategy's 1h, whose first came with the rows' first.
        assertEquals(answer().toInformativeCandles(own, emptyList()).candles, answer(groups = emptyList()).toLongerCandles("1h").candles)
        assertEquals(setOf(83), (0..24).map { answer(first = it, groups = emptyList()).toLongerCandles("1h").candles.size }.toSet())
    }

    @Test
    fun aWeekStartsOnMonday() {
        val day = 24 * HOUR
        val columns = listOf("__date_ts", "open", "high", "low", "close", "volume")
        val days = (20_000L until 20_300L).map { JsonArray(listOf(JsonPrimitive(it * day)) + List(5) { JsonPrimitive(1.0) }) }
        val weeks = PairCandlesDto("SOL/USDT", "1d", columns, columns, days, 300).toLongerCandles("1w").candles
        assertEquals(42, weeks.size)
        // 2 June 2025 was one.
        assertTrue(Instant.parse("2025-06-02T00:00:00Z").toEpochMilliseconds() in weeks.map { it.timestamp })
    }

    @Test
    fun theDemoBotHasFourHours() = runTest {
        val dto = DemoFreqTrade { 1_790_000_000_000L }.pairCandles("ETH/USDT", ALL_CANDLES, null)
        val four = dto.toInformatives("ETH/USDT").single()
        assertEquals("4h" to true, four.timeframe to four.isOwnPair)
        val result = dto.toInformativeCandles(four, listOf("ema20_4h"))
        assertTrue(result.candles.size > 300)
        assertEquals(setOf(4 * HOUR), result.candles.zipWithNext { a, b -> b.timestamp - a.timestamp }.toSet())
    }
}
