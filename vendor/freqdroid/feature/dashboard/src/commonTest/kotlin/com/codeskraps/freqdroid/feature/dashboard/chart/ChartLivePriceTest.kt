package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.dashboard.NoRemote
import com.codeskraps.freqdroid.feature.dashboard.StatsRig
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.openTrade
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FIVE = 300_000L

/** The chart between two of the bot's candles. The test's clock starts at 0, as the newest one closes. */
internal class ChartLivePriceTest : StatsTestBase() {

    private object Candles : BotStatsRemoteDataSource by NoRemote() {
        override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int) = CandleResult(
            timeframe = "5m",
            candles = listOf(Candle(-2 * FIVE, 9.0, 9.0, 9.0, 9.0, 1.0), Candle(-FIVE, 10.0, 10.0, 10.0, 10.0, 1.0))
        )
    }

    private object NoDetails : TradeRemoteDataSource {
        override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int) = error("unused")
        override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = emptyMap()
        override suspend fun fetchTradeDetail(botId: Long, tradeId: Int) = error("unused")
    }

    private object NoPlots : PlotConfigLocalDataSource {
        override fun observeTemplates(botId: Long) = flowOf(emptyList<PlotConfig>())
        override suspend fun getById(id: Long): PlotConfig? = null
        override suspend fun saveTemplate(botId: Long, config: PlotConfig) = 0L
        override suspend fun deleteTemplate(id: Long) = Unit
        override suspend fun getActive(botId: Long): PlotConfig? = null
        override suspend fun setActive(botId: Long, config: PlotConfig) = Unit
    }

    private fun chart(rig: StatsRig) = ChartViewModel(
        rig.botSource, Candles, rig.trades, NoDetails, NoPlots, rig.settings, engine = rig.engine
    )

    private fun StatsRig.rate(rate: Double?) {
        trades.trades.value = listOf(openTrade(1, 1).copy(currentRate = rate))
    }

    @Test
    fun theNewestCandleFollowsTheOpenTradesRate() = statsTest(bot(1)) { rig ->
        rig.rate(11.0)
        val chart = chart(rig)
        chart.startAutoRefresh()
        chart.load("ETH/USDT", 1)
        advanceTimeBy(1_000)
        assertEquals(listOf(-FIVE, 0L), chart.state.value.drawnCandles.map { it.timestamp })
        assertEquals(11.0, chart.state.value.drawnCandles.last().close)

        rig.rate(12.0)
        advanceTimeBy(5_000)
        assertEquals(Candle(0, 10.0, 12.0, 10.0, 12.0, 0.0), chart.state.value.drawnCandles.last())

        // The trade closed: back to what the bot sends.
        rig.trades.trades.value = emptyList()
        advanceTimeBy(5_000)
        assertEquals(chart.state.value.candles, chart.state.value.drawnCandles)

        chart.stopAutoRefresh()
        advanceTimeBy(100)
        val asked = rig.fetchesOf(SyncKind.OpenTrades).size
        advanceTimeBy(60_000)
        assertEquals(asked, rig.fetchesOf(SyncKind.OpenTrades).size)
    }

    @Test
    fun aPairWithNoOpenTradeStaysAtTheBotsCandles() = statsTest(bot(1)) { rig ->
        rig.rate(11.0)
        val chart = chart(rig)
        chart.startAutoRefresh()
        chart.load("BTC/USDT", 1)
        advanceTimeBy(11_000)
        assertEquals(chart.state.value.candles, chart.state.value.drawnCandles)
        chart.stopAutoRefresh()
    }
}
