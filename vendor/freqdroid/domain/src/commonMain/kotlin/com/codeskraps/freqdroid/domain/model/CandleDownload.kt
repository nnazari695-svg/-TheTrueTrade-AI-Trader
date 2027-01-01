package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

/** A pair's candles of one timeframe on a backtest server. It doesn't say which dates they cover. */
data class StoredCandles(val pair: String, val timeframe: String)

/** The candles a backtest server has, and what it can do about more. */
data class CandleStore(
    val stored: List<StoredCandles> = emptyList(),
    /** From its config: downloads come from it. Blank when it doesn't say. */
    val exchange: String = "",
    /** It trades futures, whose pairs are named "BTC/USDT:USDT". */
    val futures: Boolean = false,
    /** API 2.41. */
    val canDownload: Boolean = false,
    /** Whether it can add candles from before the ones it has (API 2.46). */
    val canPrepend: Boolean = false
) {
    /** The shortest first. */
    val timeframes: List<String> get() = stored.map { it.timeframe }.distinct().sortedBy { timeframeMinutes(it) ?: Int.MAX_VALUE }
    val pairs: List<String> get() = stored.map { it.pair }.distinct().sorted()
}

/** Candles to download. The pairs are as typed: FreqTrade finds "kPEPE/USDC" whatever the case. */
@Serializable
data class CandleRequest(
    val pairs: List<String>,
    val timeframes: List<String>,
    /** FreqTrade's: "20260101-20260201", open at the end for up to now. */
    val timerange: String
)

/** What a server says of a download. */
sealed interface CandleJob {
    /**
     * @property step what it's on in FreqTrade's words ("Downloading BTC/USDT"), blank before it says.
     * @property progress 0 to 1.
     */
    data class Running(val step: String = "", val progress: Double = 0.0) : CandleJob
    /** It has gone through every pair. FreqTrade doesn't say which it couldn't get: only its log does. */
    data object Ended : CandleJob
    data class Failed(val message: String) : CandleJob

    /** The server knows no such job: it was restarted. */
    data object Unknown : CandleJob
}
