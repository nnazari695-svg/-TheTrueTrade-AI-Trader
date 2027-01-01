package com.codeskraps.freqdroid.core.remote.dto

import io.github.aakira.napier.Napier
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation

@Serializable
data class PairCandlesDto(
    @SerialName("pair") val pair: String = "",
    @SerialName("timeframe") val timeframe: String = "",
    @SerialName("columns") val columns: List<String> = emptyList(),
    // Every column the strategy produces. With POST /pair_candles `columns` holds only the
    // requested ones, so the plot-config editor's column list has to come from here.
    @SerialName("all_columns") val allColumns: List<String> = emptyList(),
    @SerialName("data") val data: List<JsonArray> = emptyList(),
    @SerialName("length") val length: Int = 0,
    @SerialName("annotations") val annotations: List<JsonObject> = emptyList()
)

fun PairCandlesDto.toCandleResult() = CandleResult(
    timeframe = timeframe,
    candles = toCandles(),
    annotations = toAnnotations(),
    indicatorData = toIndicatorData(),
    availableColumns = toAvailableColumns()
)

fun PairCandlesDto.toCandles(): List<Candle> {
    // __date_ts holds the unix timestamp in milliseconds; "date" is a human-readable string
    val tsIdx    = columns.indexOf("__date_ts").takeIf { it >= 0 }
        ?: columns.indexOf("date").takeIf { it >= 0 }
        ?: return emptyList()
    val openIdx  = columns.indexOf("open").takeIf  { it >= 0 } ?: return emptyList()
    val highIdx  = columns.indexOf("high").takeIf  { it >= 0 } ?: return emptyList()
    val lowIdx   = columns.indexOf("low").takeIf   { it >= 0 } ?: return emptyList()
    val closeIdx = columns.indexOf("close").takeIf { it >= 0 } ?: return emptyList()
    val volIdx   = columns.indexOf("volume").takeIf { it >= 0 } ?: -1

    Napier.d("toCandles: using tsIdx=$tsIdx (col=${columns.getOrNull(tsIdx)}) openIdx=$openIdx")

    return data.mapNotNull { row ->
        val timestamp = row.getOrNull(tsIdx)?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
        val open  = row.getOrNull(openIdx)?.jsonPrimitive?.doubleOrNull  ?: return@mapNotNull null
        val high  = row.getOrNull(highIdx)?.jsonPrimitive?.doubleOrNull  ?: return@mapNotNull null
        val low   = row.getOrNull(lowIdx)?.jsonPrimitive?.doubleOrNull   ?: return@mapNotNull null
        val close = row.getOrNull(closeIdx)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
        val vol   = if (volIdx >= 0) row.getOrNull(volIdx)?.jsonPrimitive?.doubleOrNull ?: 0.0 else 0.0
        Candle(timestamp = timestamp, open = open, high = high, low = low, close = close, volume = vol)
    }
}

/** The newest candle's close, or null when there are no rows or no close column. */
fun PairCandlesDto.lastClose(): Double? {
    val closeIdx = columns.indexOf("close").takeIf { it >= 0 } ?: return null
    return data.lastOrNull()?.getOrNull(closeIdx)?.jsonPrimitive?.doubleOrNull
}

private val ohlcvColumns = setOf("__date_ts", "date", "open", "high", "low", "close", "volume")

fun PairCandlesDto.toAvailableColumns(): List<String> =
    allColumns.ifEmpty { columns }.filter { it !in ohlcvColumns }

/** Body of `POST /pair_candles` (API 2.35+), FreqTrade's `PairCandlesRequest`. */
@Serializable
data class PairCandlesRequest(
    @SerialName("pair") val pair: String,
    @SerialName("timeframe") val timeframe: String,
    @SerialName("limit") val limit: Int? = null,
    @SerialName("columns") val columns: List<String>? = null
)

/** Body of `POST /backtest/history/{file}/{strategy}/pair_history` (API 2.51), `BacktestPairHistoryRequest`. */
@Serializable
data class BacktestPairHistoryRequest(
    @SerialName("pair") val pair: String,
    @SerialName("columns") val columns: List<String>,
    @SerialName("timerange") val timerange: String
)

/** Body of `POST /pair_history` (API 2.35), `PairHistoryRequest`. Null: no strategy, and the rest as the server's config has it. */
@Serializable
data class PairHistoryRequest(
    @SerialName("pair") val pair: String,
    @SerialName("timeframe") val timeframe: String,
    @SerialName("columns") val columns: List<String>,
    @SerialName("timerange") val timerange: String,
    @SerialName("strategy") val strategy: String? = null,
    @SerialName("trading_mode") val tradingMode: String? = null,
    @SerialName("margin_mode") val marginMode: String? = null
)

fun PairCandlesDto.toIndicatorData(): Map<String, List<Double?>> {
    val result = mutableMapOf<String, MutableList<Double?>>()
    val indicatorIndices = columns.mapIndexedNotNull { idx, col ->
        if (col !in ohlcvColumns) col to idx else null
    }
    for ((col, idx) in indicatorIndices) {
        result[col] = data.map { row ->
            row.getOrNull(idx)?.jsonPrimitive?.doubleOrNull
        }.toMutableList()
    }
    return result
}

fun PairCandlesDto.toAnnotations(): List<ChartAnnotation> {
    return annotations.mapNotNull { obj ->
        try {
            val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val color = obj["color"]?.jsonPrimitive?.contentOrNull
            val label = obj["label"]?.jsonPrimitive?.contentOrNull

            when (type) {
                "area" -> ChartAnnotation.Area(
                    startMs = obj["start"]?.parseTimestamp(),
                    endMs = obj["end"]?.parseTimestamp(),
                    yStart = obj["y_start"]?.jsonPrimitive?.doubleOrNull,
                    yEnd = obj["y_end"]?.jsonPrimitive?.doubleOrNull,
                    color = color,
                    label = label
                )
                "line" -> ChartAnnotation.Line(
                    startMs = obj["start"]?.parseTimestamp(),
                    endMs = obj["end"]?.parseTimestamp(),
                    yStart = obj["y_start"]?.jsonPrimitive?.doubleOrNull,
                    yEnd = obj["y_end"]?.jsonPrimitive?.doubleOrNull,
                    width = obj["width"]?.jsonPrimitive?.floatOrNull ?: 2f,
                    lineStyle = obj["line_style"]?.jsonPrimitive?.contentOrNull ?: "solid",
                    color = color,
                    label = label
                )
                "point" -> ChartAnnotation.Point(
                    xMs = obj["x"]?.parseTimestamp(),
                    y = obj["y"]?.jsonPrimitive?.doubleOrNull,
                    size = obj["size"]?.jsonPrimitive?.floatOrNull ?: 10f,
                    shape = obj["shape"]?.jsonPrimitive?.contentOrNull ?: "circle",
                    color = color,
                    label = label
                )
                else -> null
            }
        } catch (e: Exception) {
            Napier.w("Failed to parse annotation: ${e.message}")
            null
        }
    }
}

/**
 * Parse a datetime value from an annotation field.
 * FreqTrade sends ISO datetime strings like "2024-01-01 00:00:00".
 */
private fun JsonElement.parseTimestamp(): Long? {
    val str = jsonPrimitive.contentOrNull ?: return null
    return parseAnnotationDateToMs(str)
}

/**
 * Parse FreqTrade annotation datetime strings to unix milliseconds.
 * Formats: "2026-02-25 14:30:00+00:00", "2026-02-25T14:30:00", "2026-02-25 14:30:00"
 */
internal fun parseAnnotationDateToMs(date: String): Long? {
    return try {
        val s = date.trim().replace(' ', 'T').take(19)
        if (s.length < 19) return null
        val year   = s.substring(0, 4).toInt()
        val month  = s.substring(5, 7).toInt()
        val day    = s.substring(8, 10).toInt()
        val hour   = s.substring(11, 13).toInt()
        val minute = s.substring(14, 16).toInt()
        val second = s.substring(17, 19).toInt()

        val y = if (month <= 2) year - 1 else year
        val m = if (month <= 2) month + 9 else month - 3
        val jdn = (365L * y + y / 4 - y / 100 + y / 400
                + (153 * m + 2) / 5 + day + 1721119)
        val epochDays = jdn - 2440588L
        ((epochDays * 86400L + hour * 3600L + minute * 60L + second) * 1000L)
    } catch (_: Exception) {
        null
    }
}
