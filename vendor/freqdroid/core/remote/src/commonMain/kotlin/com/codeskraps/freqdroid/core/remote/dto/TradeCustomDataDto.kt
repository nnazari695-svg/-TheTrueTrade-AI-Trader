package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.TradeCustomData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * One trade's entry in `GET /trades/{id}/custom-data` and `GET /trades/open/custom-data`
 * (ListCustomData in FreqTrade's api_schemas.py). A trade without data isn't listed at all.
 */
@Serializable
data class TradeCustomDataDto(
    @SerialName("trade_id") val tradeId: Int = 0,
    @SerialName("custom_data") val customData: List<CustomDataEntryDto> = emptyList()
)

/** CustomDataEntry: `value` is whatever the strategy stored, already converted back from `type`. */
@Serializable
data class CustomDataEntryDto(
    @SerialName("key") val key: String = "",
    @SerialName("type") val type: String = "",
    @SerialName("value") val value: JsonElement? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String? = null
)

/** [tradeId]'s entries, by key. */
fun List<TradeCustomDataDto>.toTradeCustomData(tradeId: Int): List<TradeCustomData> =
    filter { it.tradeId == tradeId }
        .flatMap { it.customData }
        .map {
            TradeCustomData(
                key = it.key,
                type = it.type,
                value = it.value.displayValue(),
                createdAt = it.createdAt,
                updatedAt = it.updatedAt
            )
        }
        .sortedBy { it.key }

/** Strings and numbers as they are, null as a dash, lists and dicts as compact JSON. */
private fun JsonElement?.displayValue(): String = when (this) {
    null, JsonNull -> "–"
    is JsonPrimitive -> content
    else -> toString()
}
