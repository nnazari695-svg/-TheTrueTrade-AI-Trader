package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val MIN = 60_000L
private const val FIVE = 5 * MIN

class LiveCandlesTest {
    // Closed at 10 min, fetched just after.
    private val last = candle(FIVE, open = 100.0, high = 104.0, low = 99.0, close = 102.0)
    private val fetchedAt = 2 * FIVE + 5_000

    private fun candle(at: Long, open: Double, high: Double = open, low: Double = open, close: Double = open, volume: Double = 0.0) =
        Candle(at, open, high, low, close, volume)

    private fun List<Candle>.price(price: Double, atMs: Long, last: Candle = this@LiveCandlesTest.last, fetchedAtMs: Long = fetchedAt) =
        withPrice(price, atMs, last, fetchedAtMs, FIVE)

    @Test
    fun theFormingCandleOpensAtTheLastCloseAndFollowsThePrice() {
        var live = emptyList<Candle>().price(103.0, 2 * FIVE + 10_000)
        assertEquals(listOf(candle(2 * FIVE, 102.0, high = 103.0, low = 102.0, close = 103.0)), live)
        live = live.price(105.0, 2 * FIVE + 20_000).price(101.0, 2 * FIVE + 30_000)
        assertEquals(listOf(candle(2 * FIVE, 102.0, high = 105.0, low = 101.0, close = 101.0)), live)
    }

    @Test
    fun aCandleTheBotHasNotSentStaysWhileTheNextForms() {
        val live = emptyList<Candle>().price(103.0, 2 * FIVE + 10_000).price(104.0, 3 * FIVE + 1_000)
        assertEquals(listOf(2 * FIVE, 3 * FIVE), live.map { it.timestamp })
        assertEquals(candle(3 * FIVE, 103.0, high = 104.0, close = 104.0), live.last())

        // The bot sends it: its own replaces ours, and the next opens at the real close.
        val sent = candle(2 * FIVE, 102.0, high = 106.0, low = 100.0, close = 102.5)
        assertEquals(
            listOf(candle(3 * FIVE, 102.5, high = 104.0, low = 102.5, close = 104.0)),
            live.after(sent, 3 * FIVE + 6_000, FIVE)
        )
    }

    @Test
    fun aPriceAfterAMissingCandleOrBeforeTheLastOneAddsNothing() {
        assertEquals(emptyList(), emptyList<Candle>().price(103.0, 3 * FIVE + 1_000))
        // Left over from before the candles, or a clock that's behind.
        assertEquals(emptyList(), emptyList<Candle>().price(103.0, FIVE + 1_000))
        assertEquals(emptyList(), emptyList<Candle>().price(103.0, 1_000))
    }

    @Test
    fun aFormingCandleTheServerSendsMovesInPlace() {
        val forming = last.copy(volume = 7.0)
        val at = FIVE + MIN
        val live = emptyList<Candle>().price(98.0, at, forming, fetchedAtMs = at)
        assertEquals(listOf(forming.copy(low = 98.0, close = 98.0)), live)
        assertEquals(listOf(candle(0, 1.0), live.single()), withLive(listOf(candle(0, 1.0), forming), live))
        // Its close has come: the server's figures are the final ones.
        assertEquals(emptyList(), live.after(last, fetchedAt, FIVE))
    }

    @Test
    fun theNumberOfCandlesStaysTheSame() {
        val candles = listOf(candle(-FIVE, 1.0), candle(0, 1.0), last)
        val live = emptyList<Candle>().price(103.0, 2 * FIVE).price(104.0, 3 * FIVE)
        assertEquals(listOf(last) + live, withLive(candles, live))
        assertEquals(candles, withLive(candles, emptyList()))
    }

    @Test
    fun linesHoldTheirLastValueAndDotsDoNot() {
        val candles = listOf(candle(0, 1.0), last)
        val live = emptyList<Candle>().price(103.0, 2 * FIVE)
        val plot = PlotConfig(name = "", mainPlot = mapOf("ema" to IndicatorConfig(), "dip" to IndicatorConfig(type = ChartType.SCATTER)))
        val data = mapOf<String, List<Double?>>("ema" to listOf(1.0, 2.0), "dip" to listOf(null, 3.0))
        assertEquals(mapOf("ema" to listOf(2.0, 2.0), "dip" to listOf(3.0, null)), withLive(data, candles, live, plot))
        assertEquals(data, withLive(data, candles, emptyList(), plot))
    }

    @Test
    fun monthsHaveNoFixedLength() {
        assertEquals(FIVE, liveCandleMs("5m"))
        assertNull(liveCandleMs("1M"))
        assertNull(liveCandleMs(""))
    }

    @Test
    fun weeksStartWhereTheBotsDo() {
        val week = 7 * 24 * 60 * MIN
        val monday = 4 * 24 * 60 * MIN // 5 January 1970
        val live = emptyList<Candle>().withPrice(2.0, monday + week + MIN, candle(monday, 1.0), monday + week, week)
        assertEquals(monday + week, live.single().timestamp)
    }
}
