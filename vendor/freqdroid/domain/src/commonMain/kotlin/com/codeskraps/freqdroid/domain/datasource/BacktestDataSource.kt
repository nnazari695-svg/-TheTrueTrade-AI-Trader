package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint

/** A pair's [candles] with the strategy's indicators and signals, for a backtest's chart. */
data class BacktestCandles(
    val candles: CandleResult,
    val strategy: ChartStrategy = ChartStrategy.Saved
)

/** Whose indicators and signals [BacktestCandles] has. */
sealed interface ChartStrategy {
    /** The strategy as it ran, saved in the result. */
    data object Saved : ChartStrategy
    /** The one in the server's folder, as it is now. */
    data object Current : ChartStrategy
    /** Nobody's: the server couldn't run either, and said [why]. */
    data class None(val why: String) : ChartStrategy
}

/** The backtests saved on a FreqTrade webserver ([com.codeskraps.freqdroid.domain.model.BotKind.BACKTEST]). */
interface BacktestDataSource {
    /** Every saved run, the newest first. */
    suspend fun runs(server: Bot): List<BacktestRun>

    /** One run with all its trades: megabytes for a long one, so it can take a while. */
    suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult

    /**
     * The wallet candle by candle, open trades included, thinned to what a chart shows. Null when
     * the server or the file has none (FreqTrade before 2026.4): [BacktestResult.equity] is then all there is.
     */
    suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory?

    /**
     * What 1 put in the market at the start of [filename]'s run was worth at each candle, thinned to
     * what a chart shows: the pairs it could trade, the same share in each. Null when the server or
     * the file has none.
     */
    suspend fun market(server: Bot, filename: String): List<WalletPoint>? = null

    /** Replaces a run's notes (API 2.32); blank for none. */
    suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String)

    /** Deletes [filename] from the server for good, with every strategy in it (API 2.31). */
    suspend fun delete(server: Bot, filename: String)

    /**
     * [pair]'s candles that open in [range] (epoch ms), from the data on the server, with [columns]
     * of the strategy's (its signals always come). The strategy is the one saved in [result]; when the
     * server can't (before API 2.51, or a result without it), the one in its folder, and when that
     * doesn't load either, none: the candles alone.
     */
    suspend fun candles(server: Bot, result: BacktestResult, pair: String, range: LongRange, columns: List<String>): BacktestCandles =
        throw UnsupportedOperationException("candles")

    /** The pairs and timeframes the server has candles of, in [result]'s market (spot or futures). */
    suspend fun stored(server: Bot, result: BacktestResult): List<StoredCandles> = emptyList()

    /** [of]'s candles that open in [range] (epoch ms), from the data on the server, without a strategy. */
    suspend fun storedCandles(server: Bot, result: BacktestResult, of: StoredCandles, range: LongRange): CandleResult =
        throw UnsupportedOperationException("storedCandles")

    /** What the server's [strategy] draws on its chart, as it is now: a result doesn't keep it. */
    suspend fun plotConfig(server: Bot, strategy: String): PlotConfig? = null
}
