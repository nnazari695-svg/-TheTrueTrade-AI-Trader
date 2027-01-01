package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

/** What a backtest server can run, and what it does when the request doesn't say. */
data class BacktestSetup(
    val strategies: List<String> = emptyList(),
    /** The timeframes it has candles of, the shortest first. */
    val timeframes: List<String> = emptyList(),
    /** Every pair and timeframe it has candles of. */
    val candles: List<StoredCandles> = emptyList(),
    val stakeCurrency: String = "",
    /** From its config: a number or "unlimited"; blank when it doesn't say. */
    val stakeAmount: String = "",
    /** From its config: below 0 is no limit, 0 when it doesn't say. */
    val maxOpenTrades: Int = 0,
    /** From its config, which wins over the strategy's; blank when it leaves it to the strategy. */
    val timeframe: String = "",
    /** Whether a run can change the strategy's parameters (API 2.51). */
    val takesParameters: Boolean = false
)

/** A strategy as a backtest server, or a bot that trades with it, has it now. */
data class BacktestStrategy(
    val name: String,
    val timeframe: String = "",
    /** The ones a run can change, by space and name. */
    val parameters: List<BacktestParameter> = emptyList(),
    /** Its source's mark ([com.codeskraps.freqdroid.domain.backtest.codePrint]); blank when it wasn't sent. */
    val code: String = "",
    /** False from a FreqTrade too old to list the parameters (before API 2.47): it may have some. */
    val saysParameters: Boolean = true
)

/** A value of a strategy's parameter: [text] to show, [json] as FreqTrade takes it. */
@Serializable
data class BacktestValue(val text: String, val json: String)

data class BacktestParameter(
    val name: String,
    val space: String,
    val type: Type,
    /** What the strategy uses now; null without a default. */
    val value: BacktestValue?,
    /** What it can be, when that's a list; null for a number. */
    val options: List<BacktestValue>? = null,
    /** Where hyperopt looks, for numbers; a run may go past it. */
    val low: String = "",
    val high: String = ""
) {
    /** Names are FreqTrade's `param_type`. */
    enum class Type(val isWhole: Boolean = false) {
        IntParameter(isWhole = true), RealParameter, DecimalParameter, BooleanParameter, CategoricalParameter
    }
}

/** A parameter's value for one run. */
data class BacktestParameterChoice(val parameter: BacktestParameter, val value: BacktestValue)

/** A backtest to run. Null: what the server's config or the strategy says. */
data class BacktestRequest(
    val strategy: String,
    /** FreqTrade's: "20260101-20260201", open at either end; blank for every candle there is. */
    val timerange: String,
    val timeframe: String? = null,
    /** A shorter one to look inside the candles with. */
    val timeframeDetail: String? = null,
    /** Below 0: no limit. */
    val maxOpenTrades: Int? = null,
    /** A number or "unlimited". */
    val stakeAmount: String? = null,
    val startingBalance: Double? = null,
    val protections: Boolean = false,
    /** Answer with a saved result of the very same run from the last day, if there is one. */
    val reuse: Boolean = true,
    val parameters: List<BacktestParameterChoice> = emptyList()
)

/** What a server says of the backtest it was asked for last. */
sealed interface BacktestJob {
    /** It has none: nothing was run since it started. */
    data object None : BacktestJob

    /**
     * @property step FreqTrade's: startup, dataload, analyze, convert or backtest.
     * @property progress of that step, 0 to 1.
     */
    data class Running(val step: String = "", val progress: Double = 0.0, val trades: Int = 0) : BacktestJob

    /**
     * @property filename where it was saved; null when the server is set not to save backtests.
     * @property profit as a ratio of the starting balance.
     */
    data class Ended(val filename: String?, val strategy: String, val profit: Double?) : BacktestJob
    data class Failed(val message: String) : BacktestJob
}

/** FreqTrade's "5m", "4h", "1d", "1w" or "1M" in minutes; null for anything else. */
fun timeframeMinutes(timeframe: String): Int? {
    val count = timeframe.dropLast(1).toIntOrNull()?.takeIf { it > 0 } ?: return null
    return count * when (timeframe.last()) {
        'm' -> 1
        'h' -> 60
        'd' -> 1_440
        'w' -> 10_080
        'M' -> 43_200
        else -> return null
    }
}
