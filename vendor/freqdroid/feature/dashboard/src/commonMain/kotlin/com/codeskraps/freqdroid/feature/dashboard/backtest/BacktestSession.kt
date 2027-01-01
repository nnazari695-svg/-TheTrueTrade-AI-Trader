package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.feature.common.util.utcDateParts
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.InMemoryBotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.performanceRows
import com.codeskraps.freqdroid.domain.sync.KindFetcher
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.usecase.GetCachedTradeDetailUseCase
import com.codeskraps.freqdroid.domain.usecase.GetTradeCustomDataUseCase
import com.codeskraps.freqdroid.domain.usecase.GetTradeDetailUseCase
import com.codeskraps.freqdroid.domain.usecase.toCachedDetail
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.feature.common.screens.tradedetail.TradeDetailViewModel
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.dashboard.chart.CHART_SET_PREFIX
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartRun
import com.codeskraps.freqdroid.feature.dashboard.chart.StoredRunCandles
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartViewModel
import com.codeskraps.freqdroid.feature.dashboard.di.dashboardModule
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.RunMarketViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.RunTrades
import com.codeskraps.freqdroid.feature.dashboard.performance.rowLabel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * An opened backtest as the Stats pages see it: an app of its own ([koin]) in which [result] is the
 * only bot ([BACKTEST_BOT_ID]), with its trades and figures in memory and nothing to fetch. The pages
 * and their ViewModels are the bots' own; what they say differently of a backtest hangs on
 * [LocalBacktest].
 *
 * [app] is the real app's Koin, for the user's preferences and the usage stats. [close] it when the
 * screen goes.
 */
internal class BacktestSession private constructor(
    /** The backtest server it was opened from, for the candles of its charts. */
    serverId: Long,
    val result: BacktestResult,
    app: Koin,
    private val performance: PerformanceStats
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = InMemoryBotStatsCacheLocalDataSource()

    val koin: KoinApplication = koinApplication {
        val bot = Bot(
            id = BACKTEST_BOT_ID, name = result.strategy, apiUrl = "", username = "", password = "", kind = BotKind.TRADING
        )
        modules(
            dashboardModule,
            module {
                // The bars end with the backtest, not today.
                factory {
                    ProfitOverTimeViewModel(get(), get(), get(), get(), get(), today = { utcDateParts(result.lastDayMs) })
                }
                factory { GeneralViewModel(get(), get(), get(), get(), get(), run = result.fromMs..result.toMs) }
                factory {
                    PerformanceViewModel(
                        get(), get(), get(), get(), get(),
                        run = RunTrades(result.trades, result.balance.startingCapital, result.fromMs..result.toMs)
                    )
                }
                factory {
                    val run = ChartRun(result.fromMs, result.toMs, result.info.timeframe, StoredForRun(app, serverId, result)) { pair, range, columns ->
                        app.get<BacktestResults>().candles(serverId, result, pair, range, columns)
                    }
                    ChartViewModel(get(), get(), get(), get(), get(), get(), run = run)
                }
                factory {
                    RunMarketViewModel(
                        { app.get<BacktestResults>().market(BacktestKey(serverId, result.filename, result.strategy)) }, get(),
                        end = WalletPoint(result.toMs, result.balance.total)
                    )
                }
                single<PlotConfigLocalDataSource> { StrategyPlots(app.get(), serverId, result.strategy) }
                single<BotLocalDataSource> { OneBot(bot) }
                single<TradeLocalDataSource> { ResultTrades(result) }
                single<TradeRemoteDataSource> { ResultTradeDetails(get(), result.info.tradingMode) }
                single<TradeActionDataSource> { NoTradeActions }
                single<BotStatsCacheLocalDataSource> { cache }
                single<BotStatsRemoteDataSource> { NoServer { app.get<BacktestResults>().plotConfig(serverId, result.strategy) } }
                single<SettingsLocalDataSource> { BacktestSettings(app.get()) }
                single {
                    SyncEngine(
                        lifecycle = MutableAppLifecycle(true),
                        bots = get(),
                        // Everything is in the cache already: a page that asks for it fresh has it.
                        fetchers = SyncKind.entries.associateWith { KindFetcher { _, _ -> } },
                        events = NoBotEvents,
                        scope = scope
                    )
                }
                single<UiPrefs> { app.get() }
                single<UsageStats> { app.get() }
                factory { GetTradeDetailUseCase(get()) }
                factory { GetCachedTradeDetailUseCase(get()) }
                factory { GetTradeCustomDataUseCase(get()) }
                factory { TradeDetailViewModel(get(), get(), get(), get(), get()) }
            }
        )
    }

    private suspend fun fill() {
        // As of the backtest's end, where its balance and its curve stop.
        val at = result.toMs
        cache.saveGeneralInfo(BACKTEST_BOT_ID, result.info, at)
        cache.saveBalance(BACKTEST_BOT_ID, result.balance, at)
        cache.saveTotalStake(BACKTEST_BOT_ID, TotalStake(result.balance.total), at)
        cache.savePerformance(BACKTEST_BOT_ID, performance, at)
        cache.saveWalletHistory(BACKTEST_BOT_ID, result.equity, at)
    }

    /** Equity by the candle, in place of the balance after each close. */
    suspend fun showEquity(equity: WalletHistory) = cache.saveWalletHistory(BACKTEST_BOT_ID, equity, result.toMs)

    /** Ends its engine. Not [koin], which a screen on its way out can still read. */
    fun close() = scope.cancel()

    companion object {
        suspend fun open(serverId: Long, result: BacktestResult, app: Koin, worker: CoroutineDispatcher = Dispatchers.Default): BacktestSession {
            val performance = withContext(worker) { performanceOf(result) }
            return BacktestSession(serverId, result, app, performance).also { it.fill() }
        }
    }
}

/** A bot's `/performance`, `/entries`, `/exits` and `/mix_tags`, which a result has to work out. */
private fun performanceOf(result: BacktestResult): PerformanceStats {
    fun rows(tab: PerformanceTab) = performanceRows(result.trades, result.fills) { rowLabel(tab, it) }
    return PerformanceStats(
        performance = rows(PerformanceTab.PERFORMANCE),
        entries = rows(PerformanceTab.ENTRIES),
        exits = rows(PerformanceTab.EXITS),
        mixTags = rows(PerformanceTab.MIX_TAG)
    )
}

/**
 * The Stats pages' choices (page, profit's period, bins), kept apart from the bots' own. What
 * belongs to one backtest, the period and the charts' windows, is forgotten with it: another run's
 * dates are others.
 */
internal class BacktestSettings(private val settings: SettingsLocalDataSource) : SettingsLocalDataSource {
    private val ofThisRun = mutableMapOf<String, String>()

    private fun isOfThisRun(key: String) = key in OF_ONE_RUN

    override fun getString(key: String, default: String): String =
        if (isOfThisRun(key)) ofThisRun[key] ?: default else settings.getString(PREFIX + key, default)

    override fun putString(key: String, value: String) {
        if (isOfThisRun(key)) ofThisRun[key] = value else settings.putString(PREFIX + key, value)
    }

    override fun getSecret(key: String): String? = null
    override fun putSecret(key: String, value: String) = Unit

    companion object {
        const val PREFIX = "backtest_"
        private val OF_ONE_RUN = setOf(ViewStateKeys.STATS_PERIOD, ViewStateKeys.STATS_BOT) +
            listOf(null, BACKTEST_BOT_ID).flatMap {
                listOf(ViewStateKeys.statsCumulativeWindow(it), ViewStateKeys.statsEquityWindow(it))
            }
    }
}

/** The result as the only bot there is. */
private class OneBot(private val bot: Bot) : BotLocalDataSource {
    override fun observeBots(): Flow<List<Bot>> = flowOf(listOf(bot))
    override fun observeAllBots(): Flow<List<Bot>> = flowOf(listOf(bot))
    override suspend fun getBots() = listOf(bot)
    override suspend fun getAllBots() = listOf(bot)
    override suspend fun getEnabledBots() = listOf(bot)
    override suspend fun getBotById(id: Long) = bot.takeIf { it.id == id }
    override suspend fun existsByUrl(apiUrl: String) = false
    override suspend fun hasBots() = true
    override suspend fun insertBot(bot: Bot): Long = readOnly()
    override suspend fun setEnabled(id: Long, enabled: Boolean) = readOnly()
    override suspend fun deleteBot(id: Long) = readOnly()
    override suspend fun updateBotOrder(orderedIds: List<Long>) = readOnly()
    override suspend fun updateBotName(id: Long, name: String) = readOnly()
    override suspend fun updateBot(bot: Bot) = readOnly()
}

/** The result's trades, all closed: the lists are made once, however many cards read them. */
private class ResultTrades(result: BacktestResult) : TradeLocalDataSource {
    private val closed = result.trades.sortedByDescending { it.closeDate.orEmpty() }
    private val byId = closed.associateBy { it.tradeId }
    private val fills = result.fills
    private val fillsByTrade by lazy { fills.groupBy { it.tradeId } }

    override fun observeOpenTrades(): Flow<List<Trade>> = flowOf(emptyList())
    override fun observeClosedTrades(): Flow<List<Trade>> = flowOf(closed)
    override fun observeFills(open: Boolean): Flow<List<Fill>> = flowOf(if (open) emptyList() else fills)
    override suspend fun getRecentFillsForBot(botId: Long, limit: Int) = fills.sortedByDescending { it.orderTimestamp }.take(limit)
    override suspend fun getClosedTradeCountForBot(botId: Long) = closed.size
    override suspend fun getMaxTradeIdForBot(botId: Long) = byId.keys.maxOrNull()
    override suspend fun getTrade(botId: Long, tradeId: Int) = byId[tradeId]
    override suspend fun getFillsForTrade(botId: Long, tradeId: Int) = fillsByTrade[tradeId].orEmpty()
    override suspend fun getTradesByBotAndPair(botId: Long, pair: String) = closed.filter { it.pair == pair }
    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int) = closed.drop(offset).take(limit)
    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int) = closed.drop(offset).take(limit)
    override suspend fun countClosedTradesAllBots() = closed.size
    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> = emptySet()
    override suspend fun saveTrades(trades: List<Trade>) = readOnly()
    override suspend fun saveFills(fills: List<Fill>) = readOnly()
    override suspend fun deleteFillsByBotId(botId: Long) = readOnly()
    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) = readOnly()
    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) = readOnly()
}

/** A trade's details from the result: what a bot's `/trade/{id}` adds isn't in it. */
private class ResultTradeDetails(private val trades: TradeLocalDataSource, private val tradingMode: String) : TradeRemoteDataSource {
    override suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail =
        trades.getTrade(botId, tradeId)?.toCachedDetail(trades.getFillsForTrade(botId, tradeId))
            // For the futures section, with the funding fees.
            ?.copy(tradingMode = tradingMode.ifBlank { null })
            ?: throw IllegalStateException("This backtest has no such trade.")

    override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage = readOnly()
    override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = emptyMap()
}

private object NoTradeActions : TradeActionDataSource {
    override suspend fun forceExitLimit(botId: Long, tradeId: Int): String = readOnly()
    override suspend fun forceExitMarket(botId: Long, tradeId: Int): String = readOnly()
    override suspend fun forceExitPartial(botId: Long, tradeId: Int, orderType: String, amount: Double, price: Double?): String = readOnly()
    override suspend fun forceEnter(
        botId: Long, pair: String, side: String, orderType: String, price: Double?, stakeAmount: Double?, entryTag: String?, leverage: Double?
    ): String = readOnly()
    override suspend fun reloadTrade(botId: Long, tradeId: Int) = readOnly()
    override suspend fun deleteTrade(botId: Long, tradeId: Int): String = readOnly()
    override suspend fun cancelOpenOrder(botId: Long, tradeId: Int): String = readOnly()
}

/**
 * A chart's indicators and templates, kept with the backtest server: the templates are the
 * server's, and the set shown is the strategy's, whichever of its runs is open. That one is saved
 * as a template too, under a name the list leaves out ([CHART_SET_PREFIX]).
 */
internal class StrategyPlots(
    private val saved: PlotConfigLocalDataSource,
    private val serverId: Long,
    strategy: String
) : PlotConfigLocalDataSource {
    private val active = CHART_SET_PREFIX + strategy

    override fun observeTemplates(botId: Long): Flow<List<PlotConfig>> = saved.observeTemplates(serverId)

    override suspend fun getById(id: Long) = saved.getById(id)
    override suspend fun saveTemplate(botId: Long, config: PlotConfig) = saved.saveTemplate(serverId, config)
    override suspend fun deleteTemplate(id: Long) = saved.deleteTemplate(id)

    override suspend fun getActive(botId: Long): PlotConfig? =
        saved.observeTemplates(serverId).first().firstOrNull { it.botId == serverId && it.name == active }?.copy(id = 0, name = "")

    override suspend fun setActive(botId: Long, config: PlotConfig) {
        saved.saveTemplate(serverId, config.copy(name = active))
    }
}

/**
 * No bot to ask. Only [fetchLastPrices] is, for Market, which holds each pair until its last trade
 * then, and the chart for what the strategy draws ([plotConfig]).
 */
private class NoServer(private val plotConfig: suspend () -> PlotConfig?) : BotStatsRemoteDataSource {
    override suspend fun testConnection(url: String, username: String, password: String): BotKind = readOnly()
    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo = readOnly()
    override suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats = readOnly()
    override suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo = readOnly()
    override suspend fun fetchWalletHistory(bot: Bot): WalletHistory = readOnly()
    override suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo = readOnly()
    override suspend fun fetchPairLocks(bot: Bot): List<PairLock> = readOnly()
    override suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock> = readOnly()
    override suspend fun fetchLogs(bot: Bot, limit: Int): List<LogEntry> = readOnly()
    override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int): CandleResult = readOnly()
    override suspend fun fetchLastPrices(bot: Bot, pairs: List<String>): Map<String, Double> = emptyMap()
    override suspend fun fetchPlotConfig(bot: Bot): PlotConfig? = plotConfig()
    override suspend fun fetchHealth(bot: Bot): BotHealth = readOnly()
}

private fun readOnly(): Nothing = throw UnsupportedOperationException("A backtest has no bot")

/** What [serverId]'s server has on disk, for the chart's other timeframes and pairs. */
private class StoredForRun(private val app: Koin, private val serverId: Long, private val result: BacktestResult) : StoredRunCandles {
    override suspend fun list() = app.get<BacktestResults>().stored(serverId, result)
    override suspend fun candles(of: StoredCandles, range: LongRange) = app.get<BacktestResults>().storedCandles(serverId, result, of, range)
}
