package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.NoCandlesException
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.dashboard.NoRemote
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HOUR = 3_600_000L

/** A run of 10,000 hours, whose chart slides along it. */
internal class RunWindowTest : StatsTestBase() {

    /** The hours with candles, and what was asked for. */
    private class Server(var has: List<LongRange>) {
        val asked = mutableListOf<LongRange>()
        var error: Exception? = null

        /** The average has no value for the first 60 candles of an answer, as FreqTrade's. */
        val run = ChartRun(0L, 9_999 * HOUR, "1h") { _, range, columns ->
            asked += range
            error?.let { throw it }
            val candles = (range.first.ceilDiv(HOUR)..range.last / HOUR).filter { h -> has.any { h in it } }.map(::candle)
            if (candles.isEmpty()) throw NoCandlesException("none", 502)
            BacktestCandles(CandleResult("1h", candles, indicatorData = columns.associateWith {
                candles.mapIndexed { i, c -> if (i < 60) null else c.close }
            }))
        }

        private fun Long.ceilDiv(by: Long) = (this + by - 1).floorDiv(by)
    }

    private object NoDetails : TradeRemoteDataSource {
        override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int) = error("unused")
        override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = emptyMap()
        override suspend fun fetchTradeDetail(botId: Long, tradeId: Int) = error("unused")
    }

    private object Average : PlotConfigLocalDataSource {
        override fun observeTemplates(botId: Long) = flowOf(emptyList<PlotConfig>())
        override suspend fun getById(id: Long): PlotConfig? = null
        override suspend fun saveTemplate(botId: Long, config: PlotConfig) = 0L
        override suspend fun deleteTemplate(id: Long) = Unit
        override suspend fun getActive(botId: Long) = PlotConfig(name = "", mainPlot = mapOf("sma" to IndicatorConfig()))
        override suspend fun setActive(botId: Long, config: PlotConfig) = Unit
    }

    private object Remote : BotStatsRemoteDataSource by NoRemote()

    private class PairTrades(private val trades: List<Trade>, all: TradeLocalDataSource) : TradeLocalDataSource by all {
        override suspend fun getTradesByBotAndPair(botId: Long, pair: String) = trades
    }

    private fun chart(rig: StatsRig, server: Server, trades: List<Trade> = emptyList()) =
        ChartViewModel(rig.botSource, Remote, PairTrades(trades, rig.trades), NoDetails, Average, rig.settings, run = server.run)

    private fun ChartViewModel.hours() = state.value.candles.map { it.timestamp / HOUR }
    private fun ChartViewModel.look(hours: IntRange) = setView(hours.first * HOUR, hours.last * HOUR)

    @Test
    fun panningBackToTheStartNeverRunsOutOfCandles() = statsTest(bot(1)) { rig ->
        val server = Server(listOf(0L..9_999L))
        val chart = chart(rig, server)
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        assertEquals((9_500L..9_999L).toList(), chart.hours())
        val place = chart.state.value.run!!.place

        var first = 9_900
        while (first > 0) {
            first = (first - 40).coerceAtLeast(0)
            assertTrue(chart.hours().first() <= first, "the view is past the candles held at $first")
            chart.look(first..first + 99)
            advanceUntilIdle()
            val hours = chart.hours()
            assertEquals((hours.first()..hours.last()).toList(), hours, "one after the other, none twice")
            assertTrue(hours.size <= 3_700, "${hours.size} held")
            // Each has its average, also where two chunks meet.
            val sma = chart.state.value.indicatorData.getValue("sma")
            assertEquals(chart.state.value.candles.map { it.close }.drop(if (hours.first() == 0L) 60 else 0), sma.drop(if (hours.first() == 0L) 60 else 0))
        }
        assertEquals(0L, chart.hours().first())
        assertTrue(server.asked.size < 9, "${server.asked.size} requests")
        // The same chart all along: another would lose the pan.
        assertEquals(place, chart.state.value.run!!.place)
        assertNull(chart.state.value.more)

        // And on again: what was let go comes back.
        chart.look(chart.hours().last().toInt() - 99..chart.hours().last().toInt())
        advanceUntilIdle()
        assertTrue(chart.hours().last() - 99 >= 1_000)
        chart.look(chart.hours().last().toInt() - 99..chart.hours().last().toInt())
        advanceUntilIdle()
        assertTrue(chart.hours().first() > 0L)
    }

    @Test
    fun itStepsOverAHoleAndStopsWhereThePairsDataDoes() = statsTest(bot(1)) { rig ->
        val server = Server(listOf(3_000L..5_000L, 9_300L..9_999L))
        val chart = chart(rig, server)
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        chart.look(9_500..9_599)
        advanceUntilIdle()
        assertTrue(5_000L in chart.hours(), "4,300 empty hours are stepped over")
        chart.look(4_600..4_699)
        advanceUntilIdle()
        chart.look(4_200..4_299)
        advanceUntilIdle()
        chart.look(3_700..3_799)
        advanceUntilIdle()
        chart.look(3_200..3_299)
        advanceUntilIdle()
        assertEquals(3_000L, chart.hours().first())
        // Asked once, not at every pan.
        val asked = server.asked.size
        chart.look(3_000..3_099)
        advanceUntilIdle()
        assertEquals(asked, server.asked.size)
        // Nothing before it: the first candle of the pair is the start.
        assertEquals(0L, chart.view.value!!.first)
        assertNull(chart.state.value.run!!.paged(later = false, visible = 100f, chart.view.value))
    }

    @Test
    fun candlesThatCouldntBeHadLeaveTheChartAndAreAskedForAgain() = statsTest(bot(1)) { rig ->
        val server = Server(listOf(0L..9_999L))
        val chart = chart(rig, server)
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        server.error = IllegalStateException("Connection refused")
        chart.look(9_600..9_699)
        advanceUntilIdle()
        assertEquals(MoreCandles(later = false, failed = true), chart.state.value.more)
        assertNull(chart.state.value.error)
        assertEquals(500, chart.state.value.candles.size)
        server.error = null
        chart.retryMore()
        advanceUntilIdle()
        assertNull(chart.state.value.more)
        assertEquals(7_500L, chart.hours().first())
    }

    @Test
    fun tradesComeAndGoWithTheirCandles() = statsTest(bot(1)) { rig ->
        val trades = listOf(
            closedTrade(1, 1, openDate = "1970-12-01 00:00:00", closeDate = "1970-12-01 05:00:00"),
            closedTrade(1, 2, openDate = "1971-01-10 00:00:00", closeDate = "1971-01-10 05:00:00")
        )
        val chart = chart(rig, Server(listOf(0L..9_999L)), trades)
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        val second = chart.state.value.run!!.trades[1].openedMs / HOUR
        assertEquals(1, chart.state.value.run!!.current)
        assertEquals(listOf(second * HOUR), chart.state.value.trades.map { it.openTimestampMs })
        chart.look((second - 75).toInt()..(second + 25).toInt())
        advanceUntilIdle()
        assertEquals(1, chart.state.value.run!!.current)
        // Away from it: it isn't the one shown any more, and the arrows go from what's in view.
        chart.look((second - 400).toInt()..(second - 300).toInt())
        advanceUntilIdle()
        assertNull(chart.state.value.run!!.current)
        assertEquals(1, chart.state.value.run!!.nextTrade(chart.view.value))
        assertEquals(0, chart.state.value.run!!.previousTrade(chart.view.value))
        assertTrue(chart.state.value.trades.any { it.openTimestampMs == chart.state.value.run!!.trades[0].openedMs })
    }

    @Test
    fun readAgainItHoldsWhatItHeld() = statsTest(bot(1)) { rig ->
        val chart = chart(rig, Server(listOf(0L..9_999L)))
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        chart.look(9_510..9_609)
        advanceUntilIdle()
        val held = chart.hours()
        assertTrue(held.size > MAX_WINDOW_CANDLES)
        chart.retry()
        advanceUntilIdle()
        assertEquals(held, chart.hours())
    }

    @Test
    fun aViewOfTheChartBeforeIsNotThisOnes() = statsTest(bot(1)) { rig ->
        val chart = chart(rig, Server(listOf(0L..9_999L)))
        chart.load("BTC/USDT", 1)
        advanceUntilIdle()
        chart.look(100..199)
        assertNull(chart.view.value)
    }

    @Test
    fun aZoomedOutChartIsKeptAheadOfToo() {
        val run = Server(emptyList()).run
        val held = HeldCandles(2_000 * HOUR..3_999 * HOUR, (2_000L..3_999L).map(::candle))
        val chunk = assertNotNull(run.nextChunk(held, 2_100 * HOUR..3_900 * HOUR, 1))
        assertTrue(chunk.later)
        assertEquals(2_000, chunk.candles)
        val more = held.with(HeldCandles(chunk.range, (4_000L..5_999L).map(::candle)), chunk, 2_100 * HOUR..3_900 * HOUR)
        assertEquals(2_000 * HOUR..5_999 * HOUR, more.window)
        assertFalse(assertNotNull(run.nextChunk(more, 2_100 * HOUR..3_900 * HOUR, 1)).later)
    }

    @Test
    fun aThirtyDayIndicatorHasItsValuesFromTheFirstCandle() = runTest {
        val minute = 60_000L
        val lookBack = 30 * 24 * 12
        val old = ChartAnnotation.Line(0L, 5 * minute, 1.0, 1.0)
        val shown = ChartAnnotation.Line(100_000 * minute, 100_010 * minute, 1.0, 1.0)
        val run = ChartRun(0L, 200_000 * minute, "5m") { _, range, columns ->
            val candles = (range.first / (5 * minute)..range.last / (5 * minute)).map { Candle(it * 5 * minute, 1.0, 2.0, 0.5, 1.0, 1.0) }
            BacktestCandles(CandleResult(
                "5m", candles, indicatorData = columns.associateWith { List(candles.size) { i -> if (i < lookBack) null else 1.0 } },
                annotations = listOf(old, shown)
            ))
        }
        val answer = run.load("BTC/USDT", 100_000 * minute..102_495 * minute, listOf("gap")).candles
        assertEquals(500, answer.candles.size)
        assertEquals(List(500) { 1.0 }, answer.indicatorData.getValue("gap"))
        assertEquals(listOf<ChartAnnotation>(shown), answer.annotations, "none of the warm-up's")
    }

    @Test
    fun theWarmUpIsAMonthWithinReason() {
        fun candles(timeframe: String) = ChartRun(0L, 1L, timeframe) { _, _, _ -> error("unused") }.let { it.warmUpMs / it.candleMs }
        assertEquals(10_000L, candles("1m"))
        assertEquals(8_928L, candles("5m"))
        assertEquals(744L, candles("1h"))
        assertEquals(200L, candles("1d"))
    }

    @Test
    fun annotationsGoWithTheirCandles() {
        fun line(from: Long, to: Long) = ChartAnnotation.Line(from * HOUR, to * HOUR, 1.0, 1.0)
        val across = line(1_990, 2_010)
        val held = HeldCandles(0L..1_999 * HOUR, (0L..1_999L).map(::candle), annotations = listOf(line(710, 720), across))
        val chunk = RunChunk(1_999 * HOUR + 1_000..2_499 * HOUR, later = true, candles = 500)
        val more = held.with(
            HeldCandles(chunk.range, (2_000L..2_499L).map(::candle), annotations = listOf(across, line(2_300, 2_310))), chunk, 1_800 * HOUR..1_899 * HOUR
        )
        assertEquals(800 * HOUR, more.window.first)
        assertEquals(listOf(across, line(2_300, 2_310)), more.annotations)
    }
}

private fun candle(hour: Long) = Candle(hour * HOUR, 1.0, 2.0, 0.5, 1.0 + hour, 1.0)
