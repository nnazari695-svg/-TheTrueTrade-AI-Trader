package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.backtest.codePrint
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

@Serializable
data class StrategyListDto(val strategies: List<String> = emptyList())

/** `GET /available_pairs`: each entry is pair, timeframe and candle type. */
@Serializable
data class AvailablePairsDto(@SerialName("pair_interval") val pairInterval: List<List<String>> = emptyList())

/** An entry of `GET /background`, and the answer of `GET /background/{id}`. */
@Serializable
data class BackgroundJobDto(
    @SerialName("job_id") val id: String = "",
    @SerialName("job_category") val category: String = "",
    val status: String = "",
    val running: Boolean = false,
    @SerialName("progress_tasks") val tasks: Map<String, ProgressTaskDto>? = null,
    val error: String? = null
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BacktestNotesDto(val strategy: String, @EncodeDefault val notes: String = "")

/** `POST /backtest`. What's null is left out: the server's config, or the strategy, then decides. */
@Serializable
data class BacktestRequestDto(
    val strategy: String,
    /** Always sent: without one FreqTrade fails with "'timerange'". Empty is every candle. */
    val timerange: String,
    @SerialName("enable_protections") val enableProtections: Boolean,
    val timeframe: String? = null,
    @SerialName("timeframe_detail") val timeframeDetail: String? = null,
    @SerialName("max_open_trades") val maxOpenTrades: Int? = null,
    @SerialName("stake_amount") val stakeAmount: String? = null,
    @SerialName("dry_run_wallet") val dryRunWallet: Double? = null,
    @SerialName("backtest_cache") val backtestCache: String? = null,
    @SerialName("strategy_params") val strategyParams: List<StrategyParamInputDto>? = null
)

@Serializable
data class StrategyParamInputDto(
    @SerialName("param_type") val paramType: String,
    val name: String,
    val space: String,
    val value: JsonElement
)

fun BacktestRequest.toDto() = BacktestRequestDto(
    strategy = strategy,
    timerange = timerange,
    enableProtections = protections,
    timeframe = timeframe,
    timeframeDetail = timeframeDetail,
    maxOpenTrades = maxOpenTrades,
    stakeAmount = stakeAmount,
    dryRunWallet = startingBalance,
    // Left out, FreqTrade looks for one from the last day.
    backtestCache = if (reuse) null else "none",
    strategyParams = parameters.map {
        StrategyParamInputDto(it.parameter.type.name, it.parameter.name, it.parameter.space, Json.parseToJsonElement(it.value.json))
    }.ifEmpty { null }
)

/** `GET /backtest`. Of a finished one's result only what it was saved as and made is read: it's opened from the saved file. */
@Serializable
data class BacktestJobDto(
    val status: String = "",
    val running: Boolean = false,
    @SerialName("status_msg") val message: String = "",
    val step: String = "",
    val progress: Double = 0.0,
    @SerialName("trade_count") val tradeCount: Double? = null,
    @SerialName("backtest_result") val result: BacktestEndedDto? = null
)

@Serializable
data class BacktestEndedDto(
    val metadata: Map<String, BacktestSavedDto> = emptyMap(),
    val strategy: Map<String, BacktestMadeDto> = emptyMap()
)

@Serializable
data class BacktestSavedDto(val filename: String? = null)

@Serializable
data class BacktestMadeDto(@SerialName("profit_total") val profitTotal: Double? = null)

fun BacktestJobDto.toDomain(): BacktestJob = when {
    running -> BacktestJob.Running(step, progress.coerceIn(0.0, 1.0), tradeCount?.toInt() ?: 0)
    // An error without a message ends like this too: with nothing in it.
    status == "ended" && result?.strategy.isNullOrEmpty() -> BacktestJob.Failed("")
    status == "ended" -> {
        val name = result?.strategy?.keys?.firstOrNull().orEmpty()
        BacktestJob.Ended(
            filename = result?.metadata?.get(name)?.filename?.ifBlank { null },
            strategy = name,
            profit = result?.strategy?.get(name)?.profitTotal
        )
    }
    status == "error" -> BacktestJob.Failed(message.removePrefix("Backtest failed with ").trim())
    else -> BacktestJob.None
}

fun StrategyDto.toBacktestStrategy() = BacktestStrategy(
    name = strategy,
    timeframe = timeframe.orEmpty(),
    // The server refuses a value for one the strategy says not to load.
    parameters = params.orEmpty().filter { it.load != false }.mapNotNull { it.toBacktestParameter() }
        .sortedWith(compareBy({ it.space }, { it.name })),
    code = codePrint(code),
    saysParameters = params != null
)

private fun StrategyParamDto.toBacktestParameter(): BacktestParameter? {
    val type = BacktestParameter.Type.entries.firstOrNull { it.name == paramType } ?: return null
    fun shown(element: JsonElement) = BacktestValue(copy(value = element).displayValue(), element.toString())
    return BacktestParameter(
        name = name,
        space = space,
        type = type,
        value = value?.takeIf { it !is JsonNull }?.let(::shown),
        options = when (type) {
            BacktestParameter.Type.BooleanParameter -> listOf(true, false).map { BacktestValue(if (it) "On" else "Off", it.toString()) }
            BacktestParameter.Type.CategoricalParameter -> optRange.orEmpty().distinctBy { it.toString() }.map(::shown).let { all ->
                // "1" and 1 read alike, and an empty text like nothing: as Python writes them, more or less.
                all.map { o -> if (o.text.isBlank() || all.count { it.text == o.text } > 1) o.copy(text = o.json) else o }
            }
            else -> null
        },
        low = low?.let { copy(value = it).displayValue() }.orEmpty(),
        high = high?.let { copy(value = it).displayValue() }.orEmpty()
    ).let { p ->
        // True and False read as the choices do.
        if (type == BacktestParameter.Type.BooleanParameter) p.copy(value = p.options?.firstOrNull { it.json == p.value?.json }) else p
    }
}
