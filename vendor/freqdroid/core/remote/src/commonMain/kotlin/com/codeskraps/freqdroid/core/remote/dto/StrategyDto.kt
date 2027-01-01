package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.StrategyParameter
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * `GET /api/v1/strategy/{name}` (StrategyResponse in FreqTrade's api_schemas.py). The response
 * carries the strategy's source too: only its mark is kept ([toBacktestStrategy]).
 */
@Serializable
data class StrategyDto(
    @SerialName("strategy") val strategy: String = "",
    @SerialName("timeframe") val timeframe: String? = null,
    // Null from bots before API 2.47.
    @SerialName("params") val params: List<StrategyParamDto>? = null,
    @SerialName("code") val code: String = ""
)

/**
 * One parameter, a union on `param_type`: Int/Real/Decimal carry `low`/`high` (Decimal also
 * `decimals`), Boolean and Categorical carry `opt_range`. The summary shows the value; a backtest's run form the rest.
 */
@Serializable
data class StrategyParamDto(
    @SerialName("param_type") val paramType: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("space") val space: String = "",
    @SerialName("value") val value: JsonElement? = null,
    @SerialName("decimals") val decimals: Int? = null,
    @SerialName("low") val low: JsonElement? = null,
    @SerialName("high") val high: JsonElement? = null,
    @SerialName("opt_range") val optRange: List<JsonElement>? = null,
    /** Whether the strategy reads a value for it from outside. */
    @SerialName("load") val load: Boolean? = null
)

fun StrategyDto.toStrategyParameters(): StrategyParameters = StrategyParameters(
    strategy = strategy,
    params = params.orEmpty().map {
        StrategyParameter(
            name = it.name,
            space = it.space,
            type = it.paramType,
            value = it.displayValue()
        )
    }
)

internal fun StrategyParamDto.displayValue(): String {
    val v = value
    if (v == null || v is JsonNull) return "–"
    if (v !is JsonPrimitive) return v.toString()
    if (paramType == "DecimalParameter" && decimals != null) {
        v.doubleOrNull?.let { return formatDecimal(it, decimals) }
    }
    return v.content
}

/** [value] rounded to [decimals] places, without scientific notation. */
internal fun formatDecimal(value: Double, decimals: Int): String {
    val places = decimals.coerceIn(0, 12)
    var factor = 1L
    repeat(places) { factor *= 10 }
    val scaled = (abs(value) * factor).roundToLong()
    val sign = if (value < 0 && scaled != 0L) "-" else ""
    val whole = scaled / factor
    if (places == 0) return "$sign$whole"
    val fraction = (scaled % factor).toString().padStart(places, '0')
    return "$sign$whole.$fraction"
}
