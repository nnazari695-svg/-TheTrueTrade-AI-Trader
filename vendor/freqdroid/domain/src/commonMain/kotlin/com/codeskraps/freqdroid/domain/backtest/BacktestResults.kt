package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** One saved backtest of one saved server. */
data class BacktestKey(val serverId: Long, val filename: String, val strategy: String)

/** The backtest server a result was opened from is no longer saved in the app. */
class BacktestServerGoneException : Exception("This backtest server isn't in FreqDroid any more.")

/**
 * The opened backtests: the last [KEPT] stay in memory (a long one is tens of MB), so a trade or a
 * pair opened from a result doesn't fetch it again. Also what each made, or one run from here did, kept in the settings: the
 * server's list doesn't say it.
 */
class BacktestResults(
    private val bots: BotLocalDataSource,
    private val remote: BacktestDataSource,
    private val settings: SettingsLocalDataSource
) {
    private class Opened(val key: BacktestKey, val server: Bot, val result: BacktestResult) {
        val equityLock = Mutex()
        var equityAsked = false
        var equity: WalletHistory? = null
        val marketLock = Mutex()
        var marketAsked = false
        var market: List<WalletPoint>? = null
    }

    /** One at a time: a second screen of the same result waits for the first's rather than fetching it too. */
    private val lock = Mutex()
    private var opened: List<Opened> = emptyList()

    private val _profits = MutableStateFlow<Map<Long, Map<String, Double>>>(emptyMap())

    /** Per server, the profit (a ratio of the starting balance) of the runs opened so far, by [profitKey]. */
    val profits: StateFlow<Map<Long, Map<String, Double>>> = _profits.asStateFlow()

    suspend fun result(key: BacktestKey): BacktestResult = open(key).result

    /** The wallet candle by candle, once per result; null when the server has none for it. */
    suspend fun equity(key: BacktestKey): WalletHistory? {
        val of = open(key)
        return of.equityLock.withLock {
            if (!of.equityAsked) {
                of.equity = remote.equity(of.server, key.filename, key.strategy, of.result.equity.stakeCurrency)
                of.equityAsked = true
            }
            of.equity
        }
    }

    /** What the market did during the run ([BacktestDataSource.market]), once per result; null when the server has none for it. */
    suspend fun market(key: BacktestKey): List<WalletPoint>? {
        val of = open(key)
        return of.marketLock.withLock {
            if (!of.marketAsked) {
                of.market = remote.market(of.server, key.filename)
                of.marketAsked = true
            }
            of.market
        }
    }

    /** See [BacktestDataSource.candles]; [result] is [serverId]'s. */
    suspend fun candles(serverId: Long, result: BacktestResult, pair: String, range: LongRange, columns: List<String>): BacktestCandles =
        remote.candles(server(serverId), result, pair, range, columns)

    /** See [BacktestDataSource.stored]. */
    suspend fun stored(serverId: Long, result: BacktestResult): List<StoredCandles> = remote.stored(server(serverId), result)

    /** See [BacktestDataSource.storedCandles]. */
    suspend fun storedCandles(serverId: Long, result: BacktestResult, of: StoredCandles, range: LongRange): CandleResult =
        remote.storedCandles(server(serverId), result, of, range)

    /** See [BacktestDataSource.plotConfig]. */
    suspend fun plotConfig(serverId: Long, strategy: String): PlotConfig? = remote.plotConfig(server(serverId), strategy)

    private suspend fun server(id: Long): Bot = bots.getBotById(id) ?: throw BacktestServerGoneException()

    private suspend fun open(key: BacktestKey): Opened = lock.withLock {
        val server = server(key.serverId)
        val kept = opened.firstOrNull { it.key == key && it.server.isSameServer(server) }
        val of = kept ?: run {
            // Room first: the one that goes and the one that comes needn't both be in memory.
            opened = opened.filter { it.key != key }.takeLast(KEPT - 1)
            Opened(key, server, remote.result(server, key.filename, key.strategy))
        }
        opened = opened.filter { it !== of } + of
        if (kept == null) remember(key, of.result.info.profitClosedRatio)
        of
    }

    /** Reads what [serverId]'s runs made into [profits]. */
    fun loadProfits(serverId: Long) {
        if (serverId in _profits.value) return
        val saved = settings.getString(ViewStateKeys.backtestProfits(serverId), "").lines().mapNotNull { line ->
            val at = line.lastIndexOf(SEPARATOR)
            val ratio = if (at > 0) line.substring(at + 1).toDoubleOrNull() else null
            ratio?.let { line.substring(0, at) to it }
        }.toMap()
        _profits.update { it + (serverId to saved) }
    }

    /** [filename] is gone from [serverId], with every strategy in it. */
    suspend fun forget(serverId: Long, filename: String) {
        lock.withLock { opened = opened.filter { it.key.serverId != serverId || it.key.filename != filename } }
        loadProfits(serverId)
        save(serverId, _profits.value[serverId].orEmpty().filterKeys { it.substringBefore(SEPARATOR) != filename })
        savePrints(serverId, prints(serverId).filterKeys { it.substringBefore(SEPARATOR) != filename })
    }

    /** The strategy [key]'s run ran with; null when it wasn't started from this app, or long ago. */
    fun printOf(key: BacktestKey): StrategyPrint? = prints(key.serverId)[profitKey(key.filename, key.strategy)]

    /** Keeps what [key]'s run ran with: the server's file can change after it. */
    fun remember(key: BacktestKey, print: StrategyPrint) {
        val name = profitKey(key.filename, key.strategy)
        val all = prints(key.serverId) - name + (name to print)
        savePrints(key.serverId, all.entries.toList().takeLast(PRINTS_KEPT).associate { it.key to it.value })
    }

    private fun prints(serverId: Long): Map<String, StrategyPrint> = try {
        json.decodeFromString(printsSerializer, settings.getString(ViewStateKeys.backtestPrints(serverId), "{}"))
    } catch (_: IllegalArgumentException) {
        emptyMap()
    }

    private fun savePrints(serverId: Long, all: Map<String, StrategyPrint>) =
        settings.putString(ViewStateKeys.backtestPrints(serverId), json.encodeToString(printsSerializer, all))

    /** Keeps what [key]'s run made. */
    fun remember(key: BacktestKey, ratio: Double) {
        loadProfits(key.serverId)
        val name = profitKey(key.filename, key.strategy)
        // The latest opened last, so the oldest go first when there are too many.
        val all = _profits.value[key.serverId].orEmpty() - name + (name to ratio)
        save(key.serverId, all.entries.toList().takeLast(PROFITS_KEPT).associate { it.key to it.value })
    }

    private fun save(serverId: Long, all: Map<String, Double>) {
        settings.putString(
            ViewStateKeys.backtestProfits(serverId),
            all.entries.joinToString("\n") { "${it.key}$SEPARATOR${it.value}" }
        )
        _profits.update { it + (serverId to all) }
    }

    companion object {
        private const val KEPT = 2
        private const val PROFITS_KEPT = 300
        private const val PRINTS_KEPT = 100
        private val json = Json { ignoreUnknownKeys = true }
        private val printsSerializer = MapSerializer(String.serializer(), StrategyPrint.serializer())
        private const val SEPARATOR = '\t'

        /** A run's key in [profits]. */
        fun profitKey(filename: String, strategy: String): String = "$filename$SEPARATOR$strategy"
    }
}

/** Whether [other] is the same server with the same login, so what this one answered still holds. */
fun Bot.isSameServer(other: Bot): Boolean =
    apiUrl == other.apiUrl && username == other.username && password == other.password
