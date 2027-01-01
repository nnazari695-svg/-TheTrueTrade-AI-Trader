package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.chartlib.model.ChartOrder
import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.ColumnGroup
import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.groups
import com.codeskraps.freqdroid.domain.model.NoCandlesException
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.dashboard.NoRemote
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import com.codeskraps.freqdroid.feature.dashboard.openTrade
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FIVE = 300_000L
private const val HOUR = 12 * FIVE

/** The chart on another timeframe, and on another pair. */
internal class OtherCandlesTest : StatsTestBase() {

    private val hours = ChartCandles("ETH/USDT", "1h", isOwnPair = true, group = ColumnGroup("", "_1h"))
    private val btc = ChartCandles("BTC/USDT", "1h", isOwnPair = false, group = ColumnGroup("btc_usdt_", "_1h"))
    private val columns = listOf("rsi", "sma", "rsi_1h", "btc_usdt_rsi_1h") +
        listOf("", "btc_usdt_").flatMap { p -> listOf("date", "open", "high", "low", "close").map { "$p${it}_1h" } }

    private inner class Remote : BotStatsRemoteDataSource by NoRemote() {
        var asked = emptyList<String>()
        var othersFail = false
        var gone = false
        var down = false

        override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int) = if (down) error("Connection refused") else CandleResult(
            "5m", (-20L..-1L).map { Candle(it * FIVE, 9.0, 9.0, 9.0, 9.0, 1.0) },
            indicatorData = columns.orEmpty().associateWith { List(20) { 1.0 } }, availableColumns = this@OtherCandlesTest.columns
        )
        override suspend fun fetchOtherCandles(bot: Bot, pair: String, columns: List<String>): List<ChartCandles> {
            if (othersFail) error("Connection refused")
            return listOf(hours, btc)
        }
        override suspend fun fetchCandlesOf(bot: Bot, pair: String, candles: ChartCandles, columns: List<String>): CandleResult {
            asked = columns
            return CandleResult("1h", if (gone) emptyList() else (-30L..-1L).map { Candle(it * HOUR, 9.0, 9.0, 9.0, 9.0, 12.0) },
                indicatorData = columns.associateWith { List(30) { 50.0 } })
        }
    }

    private object NoDetails : TradeRemoteDataSource {
        override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int) = error("unused")
        override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = emptyMap()
        override suspend fun fetchTradeDetail(botId: Long, tradeId: Int) = error("unused")
    }

    private object Plots : PlotConfigLocalDataSource {
        override fun observeTemplates(botId: Long) = flowOf(emptyList<PlotConfig>())
        override suspend fun getById(id: Long): PlotConfig? = null
        override suspend fun saveTemplate(botId: Long, config: PlotConfig) = 0L
        override suspend fun deleteTemplate(id: Long) = Unit
        override suspend fun getActive(botId: Long) =
            PlotConfig(name = "", mainPlot = mapOf("sma" to IndicatorConfig()), subplots = mapOf("RSI" to mapOf("rsi" to IndicatorConfig(color = "red"))))
        override suspend fun setActive(botId: Long, config: PlotConfig) = Unit
    }

    private class PairTrades(private val trades: List<Trade>, all: TradeLocalDataSource) : TradeLocalDataSource by all {
        override suspend fun getTradesByBotAndPair(botId: Long, pair: String) = trades
    }

    @Test
    fun aBotsOtherTimeframeTakesItsPlace() = statsTest(bot(1)) { rig ->
        val trade = openTrade(1, 1).copy(currentRate = 11.0)
        rig.trades.trades.value = listOf(trade)
        val remote = Remote()
        val chart = ChartViewModel(rig.botSource, remote, PairTrades(listOf(trade), rig.trades), NoDetails, Plots, rig.settings, engine = rig.engine)
        chart.startAutoRefresh()
        // Left on by a failed check, it would keep the test going for ever.
        try {
            chart.load("ETH/USDT", 1)
            advanceTimeBy(1_000)
            assertEquals(listOf(hours, btc), chart.state.value.others)
            chart.setVisibleCandles(80f)
            val kept = rig.settings.getString(ViewStateKeys.chartVisibleCandles(1), "")

            chart.show(hours)
            assertTrue(chart.state.value.candles.isEmpty(), "none of 5m under the name of 1h")
            advanceTimeBy(1_000)
            val shown = chart.state.value
            assertEquals("1h", shown.candlesName)
            assertEquals(30, shown.candles.size)
            assertEquals(listOf("rsi_1h"), remote.asked)
            assertEquals(mapOf("RSI" to mapOf("rsi_1h" to IndicatorConfig(color = "red"))), shown.drawnPlot.subplots)
            assertTrue(shown.drawnPlot.mainPlot.isEmpty())
            assertEquals(columns, shown.availableColumns, "the sheet still adds the strategy's")
            // The pair's rate goes on in a new hour.
            assertEquals(0L to 11.0, shown.drawnCandles.last().let { it.timestamp to it.close })
            assertEquals(1, shown.trades.size)
            // Its zoom isn't the bot's.
            chart.setVisibleCandles(25f)
            assertEquals(25f, chart.state.value.shownCandles)
            assertEquals(kept, rig.settings.getString(ViewStateKeys.chartVisibleCandles(1), ""))

            chart.show(btc)
            advanceTimeBy(6_000)
            assertEquals("BTC/USDT 1h", chart.state.value.candlesName)
            assertTrue(chart.state.value.trades.isEmpty() && chart.state.value.live.isEmpty(), "ETH's trade and rate aren't BTC's")

            chart.show(null)
            advanceTimeBy(1_000)
            assertEquals("5m" to 80f, chart.state.value.let { it.candlesName to it.shownCandles })
            assertEquals(1, chart.state.value.trades.size)
        } finally {
            chart.stopAutoRefresh()
        }
    }

    @Test
    fun aFailureLeavesTheMenu() = statsTest(bot(1)) { rig ->
        val remote = Remote().apply { othersFail = true }
        val chart = ChartViewModel(rig.botSource, remote, rig.trades, NoDetails, Plots, rig.settings)
        chart.load("ETH/USDT", 1)
        advanceUntilIdle()
        assertNull(chart.state.value.error)
        assertTrue(chart.state.value.others.isEmpty())
        // Asked again with the next candles.
        remote.othersFail = false
        chart.retry()
        advanceUntilIdle()
        remote.gone = true
        chart.show(hours)
        advanceUntilIdle()
        assertNotNull(chart.state.value.error)
        assertEquals(2, chart.state.value.others.size)
        chart.show(null)
        advanceUntilIdle()
        assertNull(chart.state.value.error)
        assertEquals(20, chart.state.value.candles.size)
    }

    @Test
    fun anotherPairStartsOnTheStrategysOwn() = statsTest(bot(1)) { rig ->
        val chart = ChartViewModel(rig.botSource, Remote(), rig.trades, NoDetails, Plots, rig.settings)
        chart.load("ETH/USDT", 1)
        advanceUntilIdle()
        chart.show(hours)
        advanceUntilIdle()
        chart.showPair("SOL/USDT")
        advanceUntilIdle()
        assertNull(chart.state.value.other)
        assertEquals("5m", chart.state.value.candlesName)
        assertEquals(20, chart.state.value.candles.size)
    }

    // ── The second of two charts ──

    @Test
    fun aSecondChartGoesWithTheFirst() = statsTest(bot(1)) { rig ->
        val first = ChartViewModel(rig.botSource, Remote(), rig.trades, NoDetails, Plots, rig.settings)
        val remote = Remote()
        val second = ChartViewModel(rig.botSource, remote, rig.trades, NoDetails, Plots, rig.settings)
        second.follow(first.state.value)
        first.load("ETH/USDT", 1)
        advanceUntilIdle()
        second.follow(first.state.value)
        advanceUntilIdle()
        val shown = second.state.value
        assertEquals("1h" to 30, shown.candlesName to shown.candles.size)
        assertEquals(listOf(hours, btc), shown.others)
        assertEquals(listOf("rsi_1h"), remote.asked)

        // Its zoom and its panes are its own.
        second.setVisibleCandles(33f)
        second.show(null)
        advanceUntilIdle()
        second.setVisibleCandles(44f)
        assertEquals("", rig.settings.getString(ViewStateKeys.chartVisibleCandles(1), ""))
        assertEquals("5m" to 44f, second.state.value.let { it.candlesName to it.shownCandles })
        second.show(btc)
        advanceUntilIdle()

        // The first's indicators are the second's.
        first.removeIndicator(first.state.value.plot.groups.first())
        second.follow(first.state.value)
        assertEquals(first.state.value.plot, second.state.value.plot)

        // Another pair: nothing of the old one until its candles are there, then what was picked.
        first.showPair("SOL/USDT")
        second.follow(first.state.value)
        assertTrue(second.state.value.candles.isEmpty() && second.state.value.isLoading)
        advanceUntilIdle()
        second.follow(first.state.value)
        advanceUntilIdle()
        assertEquals("SOL/USDT" to "BTC/USDT 1h", second.state.value.let { it.pair to it.candlesName })
    }

    @Test
    fun aBacktestsSecondChartGoesWhereItsToldTo() = statsTest(bot(1)) { rig ->
        fun chart() = ChartViewModel(
            rig.botSource, Remote(), rig.trades, NoDetails, Plots, rig.settings,
            run = ChartRun(0L, 5_000 * HOUR - FIVE, "5m", Stored()) { _, range, _ -> BacktestCandles(CandleResult("5m", candles(range, FIVE))) }
        )
        val first = chart()
        first.load("ETH/USDT", 1)
        advanceUntilIdle()
        val second = chart()
        second.follow(first.state.value)
        advanceUntilIdle()
        assertEquals("1h", second.state.value.candlesName)
        assertEquals(499, second.state.value.candles.size, "the run ends within an hour")
        val end = second.state.value.run!!.window.last
        assertNull(second.lookAt(end - 10 * HOUR), "it's there")
        assertEquals(second.state.value.run!!.place + 1, second.lookAt(1_000 * HOUR))
        advanceUntilIdle()
        val hours = second.state.value.candles.map { it.timestamp / HOUR }
        assertTrue(1_000L in hours && 1_100L in hours && 800L in hours)
        // Past the run there's its end.
        assertNotNull(second.lookAt(9_000 * HOUR))
        advanceUntilIdle()
        assertEquals(4_999L, second.state.value.candles.last().timestamp / HOUR)
    }

    @Test
    fun aChartThatCantLoadHasNoSecondOne() = statsTest(bot(1)) { rig ->
        val chart = ChartViewModel(rig.botSource, Remote().apply { down = true }, rig.trades, NoDetails, Plots, rig.settings)
        chart.load("ETH/USDT", 1)
        advanceUntilIdle()
        assertTrue(chart.state.value.others.isEmpty() && chart.state.value.othersKnown)
        // While another pair's are on their way it's open again.
        chart.showPair("SOL/USDT")
        assertFalse(chart.state.value.othersKnown)
    }

    @Test
    fun anotherPairTheBotTradesHasTheStrategysIndicators() {
        val plot = PlotConfig(name = "", mainPlot = mapOf("sma" to IndicatorConfig()))
        val pair = ChartCandles("BTC/USDT", "5m", isOwnPair = false, isStrategys = false, isAnalysed = true)
        assertEquals(plot, plot.carriedTo(pair, columns))
        // Made of its own: the strategy never ran on them.
        assertTrue(plot.carriedTo(pair.copy(timeframe = "1h", isAnalysed = false), columns).mainPlot.isEmpty())
    }

    @Test
    fun aSecondChartStartsOnWhatSaysMost() {
        fun made(timeframe: String, pair: String = "ETH/USDT") = ChartCandles(pair, timeframe, isOwnPair = pair == "ETH/USDT", isStrategys = false)
        val first = ChartState(pair = "ETH/USDT", timeframe = "5m")
        val longer = listOf("15m", "30m", "1h").map { made(it) }
        assertEquals(hours, (longer.dropLast(1) + hours + btc).besides(first))
        assertEquals("30m", longer.besides(first).timeframe)
        assertEquals("15m", longer.take(1).besides(first).timeframe)
        assertEquals("BTC/USDT", listOf(made("5m", "BTC/USDT")).besides(first).pair)
    }

    // ── A backtest's ──

    /** 5,000 hours of 5m, and the server's 1h of it and of BTC. */
    private class Stored : StoredRunCandles {
        val asked = mutableListOf<Pair<StoredCandles, LongRange>>()
        override suspend fun list() = listOf("ETH/USDT", "BTC/USDT").flatMap { pair -> listOf("5m", "1h").map { StoredCandles(pair, it) } }
        override suspend fun candles(of: StoredCandles, range: LongRange): CandleResult {
            asked += of to range
            val candles = candles(range, HOUR)
            if (candles.isEmpty()) throw NoCandlesException("none", 502)
            return CandleResult("1h", candles)
        }
    }

    @Test
    fun aBacktestsOtherTimeframeSlidesToo() = statsTest(bot(1)) { rig ->
        val stored = Stored()
        val run = ChartRun(0L, 5_000 * HOUR - FIVE, "5m", stored) { _, range, _ -> BacktestCandles(CandleResult("5m", candles(range, FIVE))) }
        val trades = listOf(
            closedTrade(1, 1, openDate = "1970-03-01 10:40:00", closeDate = "1970-03-01 13:20:00"),
            closedTrade(1, 2, openDate = "1970-04-01 10:40:00", closeDate = "1970-04-01 13:20:00")
        )
        val chart = ChartViewModel(rig.botSource, Remote(), PairTrades(trades, rig.trades), NoDetails, Plots, rig.settings, run = run)
        chart.load("ETH/USDT", 1)
        advanceUntilIdle()
        val end = chart.state.value.candles.last().timestamp
        chart.setView(end - 99 * FIVE, end)
        val (own, other) = chart.state.value.others.partition { it.isOwnPair }
        assertEquals(listOf("1h"), own.map { it.timeframe })
        assertEquals(listOf("5m", "1h"), other.map { it.timeframe })

        chart.show(own.single())
        advanceUntilIdle()
        val shown = chart.state.value
        assertEquals(StoredCandles("ETH/USDT", "1h"), stored.asked.first().first)
        assertEquals(end / HOUR, shown.candles.last().timestamp / HOUR, "the same end")
        assertTrue(shown.candles.size > 400)
        // No warm-up: there's no strategy to need one.
        assertEquals(500, stored.asked.first().second.let { (it.last - it.first) / HOUR + 1 })
        // The older one is in these candles, on the hour it opened in.
        assertEquals(1, shown.trades.size)
        assertEquals(10L, shown.drawnTrades.single().openTimestampMs / HOUR % 24)
        assertEquals(0L, shown.drawnTrades.single().openTimestampMs % HOUR)

        val first = shown.candles.first().timestamp
        chart.setView(first + 10 * HOUR, first + 60 * HOUR)
        advanceUntilIdle()
        assertTrue(chart.state.value.candles.first().timestamp < first)
        assertEquals(2, chart.state.value.trades.size)
        chart.showTrade(0)
        advanceUntilIdle()
        assertEquals("1h", chart.state.value.candlesName)
        assertTrue(chart.state.value.candles.any { it.timestamp <= chart.state.value.run!!.trades[0].openedMs })

        chart.show(other.last())
        advanceUntilIdle()
        assertTrue(chart.state.value.trades.isEmpty())
        assertTrue(chart.state.value.candles.isNotEmpty())
        chart.show(null)
        advanceUntilIdle()
        assertEquals("5m", chart.state.value.timeframe)
        assertEquals(FIVE, chart.state.value.candles.let { it[1].timestamp - it[0].timestamp })

        // Back from the middle of the run, the last hour in view is there to its end.
        chart.show(own.single())
        advanceUntilIdle()
        val last = chart.state.value.candles[300].timestamp
        chart.setView(last - 50 * HOUR, last)
        advanceUntilIdle()
        chart.show(null)
        advanceUntilIdle()
        assertEquals(last + HOUR - FIVE, chart.state.value.candles.last().timestamp)
    }

    @Test
    fun aTradeIsOnTheCandleItsIn() {
        val candles = (0L..9L).map { Candle(it * HOUR, 1.0, 1.0, 1.0, 1.0, 1.0) }
        fun trade(open: Long, close: Long?) =
            ChartTrade(open, close, 1.0, 1.0, 0.0, isShort = false, isOpen = close == null, orders = listOf(ChartOrder(open, 1.0, true)))
        val moved = trade(HOUR + 11 * FIVE, 3 * HOUR).on(candles, "1h")
        assertEquals(listOf(HOUR, 3 * HOUR, HOUR), listOf(moved.openTimestampMs, moved.closeTimestampMs, moved.orders.single().timestampMs))
        // Before the first and after the last there's no candle to be on.
        assertEquals(trade(-FIVE, 40 * HOUR), trade(-FIVE, 40 * HOUR).on(candles, "1h"))
    }

    @Test
    fun theSameStretchWithinWhatReadsAsAChart() {
        assertEquals(40f, sameSpan(100f, "5m", "1h"))
        assertEquals(75f, sameSpan(900f, "5m", "1h"))
        assertEquals(500f, sameSpan(100f, "1h", "5m"))
        assertNull(sameSpan(100f, "", "5m"))
    }
}

private fun candles(range: LongRange, every: Long) =
    ((range.first + every - 1).floorDiv(every)..range.last.floorDiv(every)).filter { it >= 0 }.map { Candle(it * every, 1.0, 2.0, 0.5, 1.0, 1.0) }
