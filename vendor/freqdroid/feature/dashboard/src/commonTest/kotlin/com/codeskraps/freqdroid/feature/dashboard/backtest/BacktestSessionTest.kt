package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.ChartStrategy
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.groups
import com.codeskraps.freqdroid.feature.dashboard.FakeBots
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import com.codeskraps.freqdroid.feature.dashboard.general.within
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.screens.tradedetail.TradeDetailViewModel
import com.codeskraps.freqdroid.feature.dashboard.FakeSettings
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.balance.BalanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.CanShortViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ClosedTradesViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.RunMarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ScalingViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceRowViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.feature.dashboard.stats.StatsPeriodViewModel
import com.codeskraps.freqdroid.feature.dashboard.stats.periodLabel
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingViewModel
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogViewModel
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.WalletHistoryViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
internal class BacktestSessionTest : StatsTestBase() {

    private val from = tradeTimeMs("2025-01-01 00:00:00")!!
    private val end = tradeTimeMs("2025-06-30 23:00:00")!!
    private val trades = listOf(
        closedTrade(BACKTEST_BOT_ID, 1, profitAbs = 5.0, openDate = "2025-01-02 10:00:00", closeDate = "2025-01-03 10:00:00"),
        closedTrade(BACKTEST_BOT_ID, 2, profitAbs = -2.0, openDate = "2025-05-20 10:00:00", closeDate = "2025-05-21 10:00:00"),
        closedTrade(BACKTEST_BOT_ID, 3, profitAbs = 4.0, openDate = "2025-06-20 10:00:00", closeDate = "2025-06-30 23:00:00"),
    )
    private val result = BacktestResult(
        filename = "f", strategy = "S",
        info = BotGeneralInfoSnapshot(strategy = "S", stakeCurrency = "USDT", profitClosedCoin = 7.0, winningTrades = 2, losingTrades = 1),
        trades = trades, fills = emptyList(),
        balance = BalanceInfo(total = 107.0, stakeCurrency = "USDT", startingCapital = 100.0, managedTotal = 107.0),
        equity = WalletHistory(listOf(WalletPoint(from, 100.0), WalletPoint(end, 107.0)), null, "USDT"),
        report = BacktestReport(rejectedSignals = 0, timedOutEntries = 3, timedOutExits = 0),
        settings = emptyList(), fromMs = from, toMs = end
    )
    private val settings = FakeSettings()
    private val app = koinApplication { modules(module { single<SettingsLocalDataSource> { settings } }) }.koin

    private suspend fun open() = BacktestSession.open(SERVER, result, app, UnconfinedTestDispatcher())

    @Test
    fun everyStatsPageHasItsModel() = statsTest {
        val session = open()
        val koin = session.koin.koin
        koin.get<GeneralViewModel>()
        koin.get<BalanceViewModel>()
        koin.get<ProfitOverTimeViewModel>()
        koin.get<CumulativeProfitViewModel>()
        koin.get<ProfitDistributionViewModel>()
        koin.get<TimingViewModel>()
        koin.get<TradesLogViewModel>()
        koin.get<ClosedTradesViewModel>()
        koin.get<StatsPeriodViewModel>()
        koin.get<MarketViewModel>()
        koin.get<RunMarketViewModel>()
        koin.get<CanShortViewModel>()
        koin.get<ScalingViewModel>()
        koin.get<PerformanceViewModel>()
        koin.get<PerformanceRowViewModel>()
        koin.get<WalletHistoryViewModel>()
        koin.get<TradeDetailViewModel>()
        session.close()
    }

    @Test
    fun theWholeRunIsFreqTradesFigures() = statsTest {
        val session = open()
        val general = session.koin.koin.get<GeneralViewModel>()
        val performance = session.koin.koin.get<PerformanceViewModel>()
        advanceUntilIdle()
        assertEquals(7.0, general.state.value.botInfos.single().second.profitClosedCoin)
        assertFalse(general.state.value.isLoading)
        assertEquals(listOf("BTC/USDT" to 3), performance.state.value.stats.performance.map { it.label to it.count })
        session.close()
    }

    @Test
    fun aPeriodCountsBackFromTheBacktestsEnd() = statsTest {
        val session = open()
        val general = session.koin.koin.get<GeneralViewModel>()
        general.setPeriod(StatsPeriod.Last(StatsPeriod.Preset.MONTH).endingAt(result.toMs))
        advanceUntilIdle()
        // The last 30 days up to the end: only the third, which closed on it.
        val info = general.state.value.botInfos.single().second
        assertEquals(1, info.closedTradeCount)
        assertEquals(4.0, info.profitClosedCoin, 1e-9)
        assertEquals(end, general.state.value.periodToMs)
        session.close()
    }

    @Test
    fun theBarsEndOnTheBacktestsLastDay() = statsTest {
        val midnight = result.copy(trades = trades.take(2), toMs = tradeTimeMs("2025-05-22 00:00:00")!!)
        val session = BacktestSession.open(SERVER, midnight, app, UnconfinedTestDispatcher())
        val profit = session.koin.koin.get<ProfitOverTimeViewModel>()
        advanceUntilIdle()
        assertEquals("05/21" to -2.0, profit.state.value.buckets.last().let { it.label to it.profitAbs })
        // One closed right at the end's midnight: that day counts then.
        assertEquals(end, result.copy(toMs = end).lastDayMs)
        session.close()
    }

    @Test
    fun aTradeOpensFromTheResult() = statsTest {
        val session = open()
        val detail = session.koin.koin.get<TradeDetailViewModel>()
        detail.load(BACKTEST_BOT_ID, 2)
        advanceUntilIdle()
        assertEquals(-2.0, detail.state.value.detail?.profitAbs)
        assertNull(detail.state.value.error)
        session.close()
    }

    @Test
    fun aFuturesTradeHasItsFundingFees() = statsTest {
        val futures = result.copy(
            info = result.info.copy(tradingMode = "futures"), trades = trades.map { it.copy(fundingFees = -0.5) }
        )
        val session = BacktestSession.open(SERVER, futures, app, UnconfinedTestDispatcher())
        val detail = session.koin.koin.get<TradeDetailViewModel>()
        detail.load(BACKTEST_BOT_ID, 2)
        advanceUntilIdle()
        assertEquals("futures" to -0.5, detail.state.value.detail?.let { it.tradingMode to it.fundingFees })
        session.close()
    }

    @Test
    fun aPeriodsYearlyRatiosCountAllItsDays() = statsTest {
        suspend fun cagr(result: BacktestResult): Double {
            val session = BacktestSession.open(SERVER, result, app, UnconfinedTestDispatcher())
            val general = session.koin.koin.get<GeneralViewModel>()
            general.setPeriod(StatsPeriod.Between(from, end))
            testScheduler.advanceUntilIdle()
            return general.state.value.botInfos.single().second.cagr.also { session.close() }
        }
        // 7 on 100 over the run's 180 days, however close together the trades were.
        val expected = 1.07.pow(365.0 / 180) - 1
        assertEquals(expected, cagr(result), 1e-6)
        assertEquals(expected, cagr(result.copy(trades = trades.map { it.copy(openDate = "2025-05-01 00:00:00", closeDate = "2025-05-02 00:00:00") })), 1e-6)
        assertNull((from..end).within(PeriodWindow(from - 10, from - 1)))
    }

    @Test
    fun hiddenAmountsHideTheSettingsAmounts() {
        val hidden = { _: String -> HIDDEN_AMOUNT }
        assertEquals(HIDDEN_AMOUNT, settingText(BacktestSetting("Starting balance", "1000 USDT", isAmount = true), hidden))
        assertEquals("5m", settingText(BacktestSetting("Timeframe", "5m"), hidden))
    }

    @Test
    fun theCandlesEquityReplacesTheClosesOne() = statsTest {
        val session = open()
        val equity = session.koin.koin.get<WalletHistoryViewModel>()
        advanceUntilIdle()
        assertEquals(2, equity.state.value.timestamps.size)
        session.showEquity(WalletHistory(listOf(from, from + 1, end).map { WalletPoint(it, 100.0) }, null, "USDT"))
        advanceUntilIdle()
        assertEquals(3, equity.state.value.timestamps.size)
        session.close()
    }

    @Test
    fun choicesAreKeptApartFromTheBotsAndThePeriodNotAtAll() {
        settings.values[ViewStateKeys.STATS_PAGE] = "TIMING"
        val first = BacktestSettings(settings)
        assertEquals("", first.getString(ViewStateKeys.STATS_PAGE, ""))
        first.putString(ViewStateKeys.STATS_PAGE, "EQUITY")
        first.putString(ViewStateKeys.STATS_PERIOD, "last:YEAR")
        assertEquals("last:YEAR", first.getString(ViewStateKeys.STATS_PERIOD, ""))
        assertEquals("TIMING", settings.values[ViewStateKeys.STATS_PAGE])
        val next = BacktestSettings(settings)
        assertEquals("EQUITY", next.getString(ViewStateKeys.STATS_PAGE, ""))
        assertEquals("", next.getString(ViewStateKeys.STATS_PERIOD, ""))
    }

    @Test
    fun aStretchToTheEndSaysItsLastMonthNotNow() {
        val label = periodLabel(StatsPeriod.Between(from, null), end)
        assertEquals("Jan ’25–Jun ’25", label)
        assertEquals("3M", periodLabel(StatsPeriod.Last(StatsPeriod.Preset.THREE_MONTHS), end))
    }

    @Test
    fun theReportLeavesOutWhatNeverHappened() {
        assertEquals(listOf("Entry signals rejected" to "0", "Entries timed out" to "3"), missedLines(result).map { it.label to it.value })
        assertEquals("0.4768", pValueText(0.47683))
        assertEquals("<0.0001", pValueText(0.00001))
        assertEquals("1.0000", pValueText(1.0))
    }

    @Test
    fun aChartGoesThroughTheRunTradeByTrade() = statsTest {
        val asked = mutableListOf<Pair<LongRange, List<String>>>()
        var strategy: ChartStrategy = ChartStrategy.Saved
        // The server is down at first.
        var error: Exception? = IllegalStateException("Connection refused")
        val server = object : BacktestDataSource {
            override suspend fun runs(server: Bot) = emptyList<BacktestRun>()
            override suspend fun result(server: Bot, filename: String, strategy: String) = result
            override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? = null
            override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) = Unit
            override suspend fun delete(server: Bot, filename: String) = Unit
            override suspend fun plotConfig(server: Bot, strategy: String): PlotConfig {
                error?.let { throw it }
                return PlotConfig(name = "Strategy", mainPlot = mapOf("ema" to IndicatorConfig()))
            }
            override suspend fun candles(
                server: Bot, result: BacktestResult, pair: String, range: LongRange, columns: List<String>
            ): BacktestCandles {
                error?.let { throw it }
                asked += range to columns
                return BacktestCandles(CandleResult("1h", listOf(Candle(range.last, 1.0, 1.0, 1.0, 1.0, 1.0)), indicatorData = columns.associateWith { listOf(1.0) }), strategy)
            }
        }
        val plots = FakePlots()
        val real = koinApplication {
            modules(module {
                single<SettingsLocalDataSource> { settings }
                single<PlotConfigLocalDataSource> { plots }
                single { BacktestResults(FakeBots(listOf(bot(SERVER))), server, settings) }
            })
        }.koin
        val hourly = result.copy(info = result.info.copy(timeframe = "1h"))
        val session = BacktestSession.open(SERVER, hourly, real, UnconfinedTestDispatcher())
        val chart = session.koin.koin.get<ChartViewModel>()
        val hour = 3_600_000L

        chart.load("BTC/USDT", BACKTEST_BOT_ID, tradeId = 2)
        assertTrue(chart.state.value.isLoading)
        advanceUntilIdle()
        assertEquals("Connection refused", chart.state.value.error)
        assertTrue(chart.state.value.plotUnknown)
        // Retry brings what the strategy draws as well as the candles, in the same place.
        error = null
        chart.retry()
        advanceUntilIdle()
        assertFalse(chart.state.value.plotUnknown)
        assertEquals(setOf("ema"), chart.state.value.plot.mainPlot.keys)
        assertEquals(1, chart.state.value.run?.current)
        assertEquals(tradeTimeMs("2025-05-21 10:00:00")!! + 20 * hour, asked.single().first.last)
        assertEquals(listOf("ema"), asked.single().second)
        assertEquals(1, chart.state.value.trades.size)
        // Nothing newer to come.
        chart.startAutoRefresh()
        advanceUntilIdle()
        assertEquals(1, asked.size)

        // The last one: held 253 hours, which all fit across.
        chart.showTrade(chart.state.value.run!!.nextTrade(null)!!)
        advanceUntilIdle()
        assertEquals(end, asked.last().first.last)
        assertEquals(273f, chart.state.value.shownCandles)
        assertNull(chart.state.value.run!!.nextTrade(null))

        // A server that can't: said in place of the candles, and asked again on Retry.
        error = IllegalStateException("No data")
        chart.page(later = false)
        advanceUntilIdle()
        assertEquals("No data" to 0, chart.state.value.error to chart.state.value.candles.size)
        error = null
        strategy = ChartStrategy.Current
        chart.retry()
        advanceUntilIdle()
        assertNull(chart.state.value.error)
        assertEquals(ChartStrategy.Current, chart.state.value.run?.strategy)

        // The indicators are the strategy's, for its next chart, and no template of the user's.
        chart.removeIndicator(chart.state.value.plot.groups.single())
        chart.saveTemplate("Mine")
        advanceUntilIdle()
        assertEquals(listOf("Mine"), chart.state.value.templates.map { it.name })
        val next = BacktestSession.open(SERVER, hourly.copy(filename = "another"), real, UnconfinedTestDispatcher())
        val again = next.koin.koin.get<ChartViewModel>()
        again.load("BTC/USDT", BACKTEST_BOT_ID)
        advanceUntilIdle()
        assertEquals(emptyMap(), again.state.value.plot.mainPlot)
        assertEquals(2, again.state.value.run?.current)
        session.close()
        next.close()
    }

    @Test
    fun aChartGoesToAnotherPair() = statsTest {
        val asked = mutableListOf<Pair<String, Long>>()
        val server = object : BacktestDataSource {
            override suspend fun runs(server: Bot) = emptyList<BacktestRun>()
            override suspend fun result(server: Bot, filename: String, strategy: String) = result
            override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? = null
            override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) = Unit
            override suspend fun delete(server: Bot, filename: String) = Unit
            override suspend fun candles(
                server: Bot, result: BacktestResult, pair: String, range: LongRange, columns: List<String>
            ): BacktestCandles {
                asked += pair to range.last
                kotlinx.coroutines.delay(if (pair == "ETH/USDT") 5_000 else 100)
                return BacktestCandles(CandleResult("1h", listOf(Candle(range.last, 1.0, 1.0, 1.0, 1.0, 1.0))), ChartStrategy.Current)
            }
        }
        val real = koinApplication {
            modules(module {
                single<SettingsLocalDataSource> { settings }
                single<PlotConfigLocalDataSource> { FakePlots() }
                single { BacktestResults(FakeBots(listOf(bot(SERVER))), server, settings) }
            })
        }.koin
        val twoPairs = result.copy(
            info = result.info.copy(timeframe = "1h"), trades = trades.dropLast(1) + trades.last().copy(pair = "ETH/USDT")
        )
        val session = BacktestSession.open(SERVER, twoPairs, real, UnconfinedTestDispatcher())
        val chart = session.koin.koin.get<ChartViewModel>()
        chart.load("BTC/USDT", BACKTEST_BOT_ID, tradeId = 1)
        advanceUntilIdle()
        assertEquals(2, chart.state.value.run?.trades?.size)
        chart.showPair("ETH/USDT")
        advanceUntilIdle()
        val shown = chart.state.value
        assertEquals("ETH/USDT", shown.pair)
        // Its own trade, and the candles where that is.
        assertEquals(listOf(3), shown.run?.trades?.map { it.tradeId })
        assertEquals(0, shown.run?.current)
        assertEquals("ETH/USDT" to end, asked.last())
        assertEquals(1, shown.trades.size)
        assertEquals(ChartStrategy.Current, shown.run?.strategy)
        // Off to one and back before it answered: its late candles don't come under the other's name.
        chart.showPair("BTC/USDT")
        advanceUntilIdle()
        chart.showPair("ETH/USDT")
        chart.showPair("BTC/USDT")
        advanceUntilIdle()
        assertEquals("BTC/USDT", chart.state.value.pair)
        assertEquals(tradeTimeMs("2025-05-21 10:00:00")!! + 20 * 3_600_000L, chart.state.value.candles.single().timestamp)
        session.close()
    }

    /** As the database keeps them: per bot, one by name. */
    private class FakePlots : PlotConfigLocalDataSource {
        private val all = MutableStateFlow(emptyList<PlotConfig>())
        override fun observeTemplates(botId: Long) = all.map { list -> list.filter { it.botId == botId } }
        override suspend fun getById(id: Long) = all.value.firstOrNull { it.id == id }
        override suspend fun saveTemplate(botId: Long, config: PlotConfig): Long {
            val id = all.value.size + 1L
            all.value = all.value.filterNot { it.botId == botId && it.name == config.name } + config.copy(id = id, botId = botId)
            return id
        }
        override suspend fun deleteTemplate(id: Long) = Unit
        override suspend fun getActive(botId: Long): PlotConfig? = null
        override suspend fun setActive(botId: Long, config: PlotConfig) = error("A backtest's bot isn't in the database")
    }

    private companion object {
        const val SERVER = 7L
    }
}
