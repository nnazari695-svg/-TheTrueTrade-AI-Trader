package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.dto.BacktestPairHistoryRequest
import com.codeskraps.freqdroid.core.remote.dto.PairHistoryRequest
import com.codeskraps.freqdroid.core.remote.dto.toCandleResult
import com.codeskraps.freqdroid.core.remote.dto.toDomain
import com.codeskraps.freqdroid.core.remote.dto.toPlotConfig
import com.codeskraps.freqdroid.domain.datasource.BacktestCandles
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.ChartStrategy
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.NoCandlesException
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.thinned
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** More than a chart has pixels for. */
private const val EQUITY_POINTS = 4_000

/**
 * FreqTrade adds up each candle's mean move, which FreqUI draws as it is. Over a long run that sum
 * drifts far from what the market did (+127% for one that fell by a third): a move is on what the
 * last ones left, so they multiply.
 */
internal fun List<WalletPoint>.compounded(): List<WalletPoint> {
    var worth = 1.0
    var before = firstOrNull()?.totalQuote ?: 0.0
    return map { point ->
        worth *= 1.0 + (point.totalQuote - before)
        before = point.totalQuote
        point.copy(totalQuote = worth)
    }
}

class BacktestDataSourceImpl(private val api: FreqTradeApi) : BacktestDataSource {

    override suspend fun runs(server: Bot): List<BacktestRun> = withContext(Dispatchers.Default) {
        api.getBacktestHistory(server.apiUrl, server.username, server.password)
            .map { it.toDomain() }
            .sortedByDescending { it.ranAtMs }
    }

    override suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult =
        withContext(Dispatchers.Default) {
            val strategies = api.getBacktestResult(server.apiUrl, server.username, server.password, filename, strategy)
                .result?.strategy.orEmpty()
            val report = strategies[strategy] ?: throw BotApiException("The server has no such backtest any more", 404)
            report.toDomain(filename, strategy)
        }

    override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? =
        withContext(Dispatchers.Default) {
            val wallet = try {
                api.getBacktestWallet(server.apiUrl, server.username, server.password, filename, strategy)
            } catch (e: BotApiException) {
                // A server from before the route, or a run saved without its wallet.
                if (e.statusCode == 404) return@withContext null else throw e
            }
            wallet.points.takeIf { it.isNotEmpty() }
                ?.let { WalletHistory(it.thinned(EQUITY_POINTS), captureStartMs = null, stakeCurrency = stakeCurrency) }
        }

    override suspend fun market(server: Bot, filename: String): List<WalletPoint>? = withContext(Dispatchers.Default) {
        val sums = try {
            api.getBacktestMarketChange(server.apiUrl, server.username, server.password, filename).points
        } catch (e: BotApiException) {
            // FreqTrade has no answer of its own for a file saved without it.
            if (e.statusCode == 404 || e.statusCode == 500) return@withContext null else throw e
        }
        sums.takeIf { it.isNotEmpty() }?.compounded()?.thinned(EQUITY_POINTS)
    }

    override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) =
        needing(ApiFeature.BACKTEST_NOTES, server) {
            api.setBacktestNotes(server.apiUrl, server.username, server.password, filename, strategy, notes)
        }

    override suspend fun delete(server: Bot, filename: String) = needing(ApiFeature.BACKTEST_DELETE, server) {
        api.deleteBacktest(server.apiUrl, server.username, server.password, filename)
    }

    override suspend fun candles(
        server: Bot, result: BacktestResult, pair: String, range: LongRange, columns: List<String>
    ): BacktestCandles = withContext(Dispatchers.Default) {
        val timerange = "${range.first / 1000}-${range.last / 1000}"
        val version = api.knownApiVersion(server.apiUrl)
        if (version == null || version.supports(ApiFeature.BACKTEST_PAIR_HISTORY)) {
            try {
                val saved = api.getBacktestPairHistory(
                    server.apiUrl, server.username, server.password, result.filename, result.strategy,
                    BacktestPairHistoryRequest(pair, columns, timerange)
                )
                return@withContext BacktestCandles(saved.toCandleResult())
            } catch (e: BotApiException) {
                // An older server, a result from before FreqTrade kept the strategy in it, or one that
                // needs files the result doesn't have.
                Napier.d("candles: not with the saved strategy: ${e.message}")
            }
        }
        try {
            BacktestCandles(history(server, result, pair, result.info.timeframe, range, columns, result.strategy), ChartStrategy.Current)
        } catch (e: BotApiException) {
            // Where it traded still shows without it. No candles at all is this one's error.
            val alone = try {
                history(server, result, pair, result.info.timeframe, range, columns, strategy = null)
            } catch (none: BotApiException) {
                // FreqTrade before 2025.2 wants a strategy: why this one doesn't load says more.
                if (none.statusCode == 422) throw e
                throw none.orNoCandles(pair, result.info.timeframe)
            }
            BacktestCandles(alone, ChartStrategy.None(e.message.orEmpty()))
        }
    }

    /** "No data for BTC/USDT, 5m in 1756569300-1756719000 found." in words of the app's. */
    private fun BotApiException.orNoCandles(pair: String, timeframe: String): BotApiException =
        if (message?.startsWith("No data for") != true) this
        else NoCandlesException("The server has no $timeframe candles of $pair for this time. They can be downloaded there.", statusCode)

    private suspend fun history(
        server: Bot, result: BacktestResult, pair: String, timeframe: String, range: LongRange, columns: List<String>, strategy: String?
    ): CandleResult = needing(ApiFeature.PAIR_HISTORY, server) {
        api.getPairHistory(
            server.apiUrl, server.username, server.password,
            PairHistoryRequest(
                pair, timeframe, columns, "${range.first / 1000}-${range.last / 1000}", strategy,
                tradingMode = result.info.tradingMode.ifBlank { null }, marginMode = result.info.marginMode.ifBlank { null }
            )
        ).toCandleResult()
    }

    override suspend fun stored(server: Bot, result: BacktestResult): List<StoredCandles> = withContext(Dispatchers.Default) {
        // A server without /pair_history has nothing to show them with.
        val version = api.knownApiVersion(server.apiUrl)
        if (version != null && !version.supports(ApiFeature.PAIR_HISTORY)) return@withContext emptyList()
        // Funding rates and mark prices are stored as candles too.
        val type = if (result.info.tradingMode == "futures") "futures" else "spot"
        api.getAvailablePairs(server.apiUrl, server.username, server.password).pairInterval
            .filter { it.size >= 2 && (it.getOrNull(2) ?: type) == type }
            .map { StoredCandles(it[0], it[1]) }.distinct()
    }

    override suspend fun storedCandles(server: Bot, result: BacktestResult, of: StoredCandles, range: LongRange): CandleResult =
        withContext(Dispatchers.Default) {
            try {
                history(server, result, of.pair, of.timeframe, range, emptyList(), strategy = null)
            } catch (e: BotApiException) {
                throw e.orNoCandles(of.pair, of.timeframe)
            }
        }

    override suspend fun plotConfig(server: Bot, strategy: String): PlotConfig = withContext(Dispatchers.Default) {
        api.getPlotConfig(server.apiUrl, server.username, server.password, strategy).toPlotConfig()
    }

    /** A server without the route answers 404 or 405, which a file it doesn't have also is: the version tells them apart. */
    private suspend fun <T> needing(feature: ApiFeature, server: Bot, block: suspend () -> T): T {
        val version = api.knownApiVersion(server.apiUrl)
        if (version != null && !version.supports(feature)) throw UnsupportedApiFeatureException(feature, version)
        return block()
    }
}
