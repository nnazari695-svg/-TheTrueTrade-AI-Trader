package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
data class WalletHistoryDto(
    @SerialName("columns") val columns: List<String> = emptyList(),
    @SerialName("data") val data: List<JsonArray> = emptyList(),
    @SerialName("length") val length: Int = 0,
    @SerialName("capture_start_ts") val captureStartTs: Long? = null
)

fun WalletHistoryDto.toWalletHistory(stakeCurrency: String): WalletHistory {
    val tsIdx = columns.indexOf("__date_ts").takeIf { it >= 0 }
        ?: return WalletHistory(emptyList(), null, stakeCurrency)
    val totalIdx = columns.indexOf("total_quote").takeIf { it >= 0 }
        ?: return WalletHistory(emptyList(), null, stakeCurrency)

    val points = data.mapNotNull { row ->
        val ts = row.getOrNull(tsIdx)?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
        val total = row.getOrNull(totalIdx)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
        WalletPoint(timestampMs = ts, totalQuote = total)
    }.sortedBy { it.timestampMs }

    return WalletHistory(
        points = points,
        captureStartMs = captureStartTs?.takeIf { it > 0L },
        stakeCurrency = stakeCurrency
    )
}
