package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunPositionTest {
    private val hour = 3_600_000L
    private fun at(date: String) = tradeTimeMs(date)!!
    private val run = ChartRun(at("2025-01-01 00:00:00"), at("2025-06-30 23:00:00"), "1h") { _, _, _ -> error("not here") }
    private fun trade(id: Int, open: String, close: String) = closedTrade(BACKTEST_BOT_ID, id, openDate = open, closeDate = close)
    private val first = trade(1, "2025-01-01 05:00:00", "2025-01-01 09:00:00")
    private val second = trade(2, "2025-03-10 00:00:00", "2025-03-10 12:00:00")
    private val long = trade(3, "2025-04-01 00:00:00", "2025-05-01 00:00:00")

    private fun on(id: Int?, visible: Float? = null) = RunPosition.of(run, listOf(long, first, second), id, visible)

    @Test
    fun itOpensOnTheTradeAskedForOrTheLast() {
        assertEquals(1, on(2).current)
        assertEquals(2, on(null).current)
        assertEquals(2, on(99).current)
        val none = RunPosition.of(run, emptyList(), null, null)
        assertNull(none.current)
        assertEquals(run.toMs, none.window.last)
        assertNull(none.previousTrade(null))
        assertNull(none.nextTrade(null))
    }

    @Test
    fun aTradeEndsNearTheRightEdge() {
        val shown = on(2)
        assertEquals(at("2025-03-10 12:00:00") + 20 * hour, shown.window.last)
        assertEquals(499 * hour, shown.window.last - shown.window.first)
        assertNull(shown.fit)
        assertEquals(setOf(2), shown.tradesShown)
        // Wider than the user's own zoom.
        assertEquals(52f, on(2, visible = 40f).fit)
    }

    @Test
    fun aLongTradeIsAllThere() {
        val shown = on(3)
        assertEquals(at("2025-04-01 00:00:00") - 20 * hour, shown.window.first)
        assertEquals(760f, shown.fit)
    }

    @Test
    fun aTradeLongerThanTheChartHoldsStillFillsIt() {
        val run = ChartRun(at("2025-01-01 00:00:00"), at("2025-06-30 23:00:00"), "5m") { _, _, _ -> error("not here") }
        val shown = RunPosition.of(run, listOf(long), 3, null)
        assertEquals(1_999 * 300_000L, shown.window.last - shown.window.first)
        assertEquals(2_000f, shown.fit)
    }

    @Test
    fun candlesOfAnotherMarketAreNoticed() {
        val candles = List(10) { Candle(it * hour, 100.0, 110.0, 90.0, 105.0, 1.0) }
        fun entry(atHour: Double, price: Double) = ChartTrade(
            openTimestampMs = (atHour * hour).toLong(), closeTimestampMs = null, openRate = price, closeRate = null,
            profitRatio = 0.0, isShort = false, isOpen = false
        )
        assertFalse(pricesDiffer(candles, listOf(entry(2.5, 100.0), entry(3.0, 110.0)), hour))
        assertTrue(pricesDiffer(candles, listOf(entry(2.0, 150.0), entry(3.0, 160.0), entry(4.0, 100.0)), hour))
        // Nothing to compare: opened before the candles, or after them.
        assertFalse(pricesDiffer(candles, listOf(entry(-1.0, 150.0), entry(20.0, 150.0)), hour))
        assertFalse(pricesDiffer(emptyList(), listOf(entry(2.0, 150.0)), hour))
    }

    @Test
    fun theRunsStartIsTheFirstCandle() {
        val shown = on(1)
        assertEquals(run.fromMs, shown.window.first)
        assertEquals(29, (shown.window.last - shown.window.first) / hour)
        // A page back would show less than is there.
        assertNull(shown.paged(later = false, visible = null))
        assertNotNull(shown.paged(later = true, visible = null))
    }

    @Test
    fun pagesOverlapAndStopAtTheEnds() {
        val shown = on(2)
        val on = shown.paged(later = true, visible = 100f)!!
        assertEquals(80 * hour, on.window.last - shown.window.last)
        assertNull(on.current)
        // From between trades, the next is the one after the window's end.
        assertEquals(2, on.nextTrade(null))
        assertEquals(1, on.previousTrade(null))
        var last = on
        while (true) last = last.paged(later = true, visible = 100f) ?: break
        assertEquals(run.toMs, last.window.last)
        assertNull(last.nextTrade(null))
        var start = on
        while (true) start = start.paged(later = false, visible = 100f) ?: break
        assertEquals(run.fromMs..run.fromMs + 100 * hour, start.window)
        assertEquals(1, start.nextTrade(null))
    }

    @Test
    fun pagesGoFromWhatIsInView() {
        // Panned to somewhere in March, a hundred candles across.
        val from = at("2025-03-20 00:00:00")
        val view = from..from + 99 * hour
        val shown = on(2)
        // The chart opens with its end 30% from the right edge: 80 candles on from here.
        assertEquals(from + 150 * hour, shown.paged(later = true, visible = 100f, view)!!.window.last)
        assertEquals(from - 10 * hour, shown.paged(later = false, visible = 100f, view)!!.window.last)
        assertNull(shown.paged(later = true, visible = 100f, run.toMs - 99 * hour..run.toMs))
        assertNull(shown.paged(later = false, visible = 100f, run.fromMs..run.fromMs + 99 * hour))
        assertNull(shown.seen(view).current)
        assertEquals(shown.window, shown.seen(view).window)
        assertEquals(1, shown.seen(shown.window).current)
    }
}
