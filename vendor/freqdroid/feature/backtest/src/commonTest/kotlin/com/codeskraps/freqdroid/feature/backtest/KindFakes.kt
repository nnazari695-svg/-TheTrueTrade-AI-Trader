package com.codeskraps.freqdroid.feature.backtest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.OpenTradesPage
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradesPage
import com.codeskraps.freqdroid.domain.model.*
import com.codeskraps.freqdroid.domain.usecase.SyncNewBotTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The saved bots in memory, with both kinds. */
internal class FakeBots(vararg saved: Bot) : BotLocalDataSource {
    val all = MutableStateFlow(saved.toList())
    private fun List<Bot>.trading() = filter { it.kind == BotKind.TRADING }
    override fun observeBots(): Flow<List<Bot>> = all.map { it.trading() }
    override fun observeAllBots(): Flow<List<Bot>> = all
    override suspend fun getBots() = all.value.trading()
    override suspend fun getAllBots() = all.value
    override suspend fun getEnabledBots() = getBots().filter { it.isEnabled }
    override suspend fun getBotById(id: Long) = all.value.firstOrNull { it.id == id }
    override suspend fun existsByUrl(apiUrl: String) = all.value.any { it.apiUrl == apiUrl }
    override suspend fun insertBot(bot: Bot): Long {
        val id = (all.value.maxOfOrNull { it.id } ?: 0) + 1
        all.value += bot.copy(id = id)
        return id
    }
    override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
    override suspend fun deleteBot(id: Long) { all.value = all.value.filter { it.id != id } }
    override suspend fun hasBots() = all.value.isNotEmpty()
    override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
    override suspend fun updateBotName(id: Long, name: String) = Unit
    override suspend fun updateBot(bot: Bot) { all.value = all.value.map { if (it.id == bot.id) bot else it } }
}

/** A server that says it's [kind], or fails with [failure], or never answers ([hangs]). */
internal class FakeServer(var kind: BotKind = BotKind.TRADING) : BotStatsRemoteDataSource {
    var failure: Exception? = null
    var hangs = false
    var asked = 0
    private suspend fun answer(): BotKind {
        asked++
        if (hangs) kotlinx.coroutines.awaitCancellation()
        failure?.let { throw it }
        return kind
    }
    override suspend fun testConnection(url: String, username: String, password: String) = answer()
    override suspend fun fetchBotKind(bot: Bot) = answer()
    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo = error("unused")
    override suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats = error("unused")
    override suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo = error("unused")
    override suspend fun fetchWalletHistory(bot: Bot): WalletHistory = error("unused")
    override suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo = error("unused")
    override suspend fun fetchPairLocks(bot: Bot): List<PairLock> = error("unused")
    override suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock> = error("unused")
    override suspend fun fetchLogs(bot: Bot, limit: Int): List<LogEntry> = error("unused")
    override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int): CandleResult = error("unused")
    override suspend fun fetchPlotConfig(bot: Bot): PlotConfig? = error("unused")
    override suspend fun fetchHealth(bot: Bot): BotHealth = error("unused")
}

/** The trade sync, never run: its scope is over. */
internal fun noTradeSync(bots: BotLocalDataSource) = SyncNewBotTradesUseCase(
    SyncTradesUseCase(NoTradeRemote, NoTrades, bots),
    CoroutineScope(Job().apply { cancel() })
)

private object NoTradeRemote : TradeRemoteDataSource {
    override suspend fun fetchTrades(bot: Bot, limit: Int, offset: Int): TradesPage = error("unused")
    override suspend fun fetchOpenTrades(botId: Long?): Map<Long, Result<OpenTradesPage>> = error("unused")
    override suspend fun fetchTradeDetail(botId: Long, tradeId: Int): TradeDetail = error("unused")
}

private object NoTrades : TradeLocalDataSource {
    override fun observeOpenTrades(): Flow<List<Trade>> = error("unused")
    override fun observeClosedTrades(): Flow<List<Trade>> = error("unused")
    override suspend fun saveTrades(trades: List<Trade>) = Unit
    override suspend fun saveFills(fills: List<Fill>) = Unit
    override fun observeFills(open: Boolean): Flow<List<Fill>> = error("unused")
    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> = error("unused")
    override suspend fun deleteFillsByBotId(botId: Long) = Unit
    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) = Unit
    override suspend fun getClosedTradeCountForBot(botId: Long): Int = 0
    override suspend fun getMaxTradeIdForBot(botId: Long): Int? = null
    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? = null
    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> = emptyList()
    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> = emptyList()
    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun countClosedTradesAllBots(): Int = 0
    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> = emptySet()
    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) = Unit
}

/** The runs [saved] on a server, or [failure]. */
internal class FakeBacktests : BacktestDataSource {
    var saved: List<BacktestRun> = emptyList()
    var failure: Exception? = null
    var listed = 0
    override suspend fun runs(server: Bot): List<BacktestRun> {
        listed++
        failure?.let { throw it }
        return saved
    }
    override suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult = error("unused")
    override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? = error("unused")

    /** Set to fail the next note or delete. */
    var refusal: Exception? = null
    override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) {
        refusal?.let { throw it }
        saved = saved.map { if (it.filename == filename && it.strategy == strategy) it.copy(notes = notes) else it }
    }
    override suspend fun delete(server: Bot, filename: String) {
        refusal?.let { throw it }
        saved = saved.filter { it.filename != filename }
    }
}

internal object NoSettings : SettingsLocalDataSource {
    override fun getString(key: String, default: String) = default
    override fun putString(key: String, value: String) = Unit
    override fun getSecret(key: String): String? = null
    override fun putSecret(key: String, value: String) = Unit
}

/** A server with strategies "S" and "Broken" that runs what it's asked, until [job] says otherwise. */
internal class FakeJobs : BacktestJobDataSource {
    var job: BacktestJob = BacktestJob.Running("backtest", 0.5, 7)
    var refusal: Exception? = null
    var running = false
    var timeframes = listOf("5m", "1h")
    val started = mutableListOf<BacktestRequest>()
    /** Per server, how long its setup takes. */
    val setupMs = mutableMapOf<Long, Long>()
    var strategyMs = 0L
    /** Per bot or server, its strategy's code and the value of "fast"; what isn't here is "x" and 8. */
    val versions = mutableMapOf<Long, Pair<String, String>>()
    val silent = mutableSetOf<Long>()
    var takesParameters = true
    override suspend fun setup(server: Bot): BacktestSetup {
        delay(setupMs[server.id] ?: 0)
        return BacktestSetup(listOf("Broken", "S"), timeframes, stakeCurrency = "USDT", takesParameters = takesParameters,
            candles = timeframes.map { StoredCandles("A/U", it) })
    }
    override suspend fun strategy(server: Bot, name: String): BacktestStrategy {
        // Cancelled, it fails as a browser's request does.
        try { delay(strategyMs) } catch (_: CancellationException) { error("Fail to fetch") }
        if (name == "Broken") error("no such thing")
        if (server.id in silent) error("no answer")
        val (code, value) = versions[server.id] ?: ("x" to "8")
        val fast = BacktestParameter("fast", "buy", BacktestParameter.Type.IntParameter, BacktestValue(value, value))
        return BacktestStrategy(name, "5m", listOf(fast), code)
    }
    override suspend fun start(server: Bot, request: BacktestRequest) {
        refusal?.let { throw it }
        started += request
    }
    override suspend fun job(server: Bot) = job
    override suspend fun isRunning(server: Bot) = running
    override suspend fun stop(server: Bot) = Unit
}

/** A server with an hour's candles of A/U that downloads what it's asked, until [job] says otherwise. */
internal class FakeCandles : CandleDownloadDataSource {
    var store = CandleStore(listOf(StoredCandles("A/U", "1h")), exchange = "binance", canDownload = true)
    var job: CandleJob = CandleJob.Running("Downloading A/U", 0.5)
    var failure: Exception? = null
    val started = mutableListOf<CandleRequest>()
    override suspend fun store(server: Bot): CandleStore = failure?.let { throw it } ?: store
    override suspend fun start(server: Bot, request: CandleRequest, earlier: Boolean): String {
        started += request
        return "job"
    }
    override suspend fun job(server: Bot, id: String) = job
    override suspend fun running(server: Bot): String? = null
}
