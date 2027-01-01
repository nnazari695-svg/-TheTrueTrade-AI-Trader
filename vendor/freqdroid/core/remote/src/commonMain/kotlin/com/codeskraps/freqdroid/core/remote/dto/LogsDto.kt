package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.LogEntry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive

// The API returns logs as a list of arrays: [timestamp, level_int, logger, level_str, message]
@Serializable
data class LogsResponseDto(
    @SerialName("log_count") val logCount: Int = 0,
    @SerialName("logs") val logs: List<JsonArray> = emptyList()
)

fun JsonArray.toLogEntry(): LogEntry {
    val ts = getOrNull(0)?.jsonPrimitive?.content ?: ""
    val level = getOrNull(3)?.jsonPrimitive?.content ?: getOrNull(1)?.jsonPrimitive?.content ?: ""
    val logger = getOrNull(2)?.jsonPrimitive?.content ?: ""
    val message = getOrNull(4)?.jsonPrimitive?.content ?: ""
    return LogEntry(timestamp = ts, level = level, logger = logger, message = message)
}
