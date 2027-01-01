package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.model.BotSysInfo
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.WalletHistory

data class CandleResult(
    val timeframe: String,
    val candles: List<Candle>,
    val annotations: List<ChartAnnotation> = emptyList(),
    val indicatorData: Map<String, List<Double?>> = emptyMap(),
    val availableColumns: List<String> = emptyList()
)

interface BotStatsRemoteDataSource {
    /** Logs in afresh and says what the server is; throws when it can't be reached or isn't FreqTrade. */
    suspend fun testConnection(url: String, username: String, password: String): BotKind

    /** What [bot]'s server is now: the same address can be started again in the other mode. */
    suspend fun fetchBotKind(bot: Bot): BotKind = BotKind.TRADING
    suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo
    /**
     * The running strategy's hyperopt parameters (`/strategy/{name}`, FreqTrade 2026.2+). Empty,
     * with a blank strategy, for older bots.
     */
    suspend fun fetchStrategyParameters(bot: Bot): StrategyParameters = StrategyParameters()
    /** The bot host's CPU, load and RAM (`/sysinfo`); null when the bot doesn't serve it. */
    suspend fun fetchSysInfo(bot: Bot): BotSysInfo? = null
    suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats
    suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo
    /**
     * FreqTrade's balance for its period profits ([TotalStake]), from `/daily?timescale=1`.
     */
    suspend fun fetchTotalStake(bot: Bot): TotalStake = TotalStake(null)
    suspend fun fetchWalletHistory(bot: Bot): WalletHistory
    suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo
    suspend fun fetchPairLocks(bot: Bot): List<PairLock>
    suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock>
    /**
     * Locks [pair] until [untilMs] (epoch ms) for [side] (`*`, `long` or `short`). Returns every
     * lock. Throws [com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException] when the
     * bot is older than FreqTrade 2024.4.
     */
    suspend fun addPairLock(bot: Bot, pair: String, side: String, untilMs: Long, reason: String?): List<PairLock> =
        throw UnsupportedOperationException("addPairLock")
    suspend fun fetchLogs(bot: Bot, limit: Int = 500): List<LogEntry>  // newest last
    suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>? = null, limit: Int = 500): CandleResult

    /**
     * What [bot] has besides [pair]'s own candles, where it holds enough for a chart: those its strategy
     * merged into them, its other pairs, and longer timeframes made of either's own.
     * [columns] are all of the strategy's ([CandleResult.availableColumns]).
     */
    suspend fun fetchOtherCandles(bot: Bot, pair: String, columns: List<String>): List<ChartCandles> = emptyList()

    /**
     * [candles] (one of [fetchOtherCandles]') of [pair]'s chart, each where it opened, with [columns] of the
     * strategy's where they have any. A longer one still forming is made from the pair's own so far.
     */
    suspend fun fetchCandlesOf(bot: Bot, pair: String, candles: ChartCandles, columns: List<String>): CandleResult =
        throw UnsupportedOperationException("fetchCandlesOf")

    /**
     * Each pair's last candle close on the bot's timeframe (one `pair_candles` call per pair).
     * Pairs that fail are left out.
     */
    suspend fun fetchLastPrices(bot: Bot, pairs: List<String>): Map<String, Double> = emptyMap()
    suspend fun fetchPlotConfig(bot: Bot): PlotConfig?
    /** `/health`: when the bot's main loop last ran, for "bot stalled" warnings. */
    suspend fun fetchHealth(bot: Bot): BotHealth
}
