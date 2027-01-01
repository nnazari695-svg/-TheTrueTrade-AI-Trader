package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.BotHealth
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `/api/v1/health` (FreqTrade's `Health` schema). Every field is null until it is known. */
@Serializable
data class HealthDto(
    @SerialName("last_process_ts") val lastProcessTs: Long? = null,
    @SerialName("bot_start_ts") val botStartTs: Long? = null
)

fun HealthDto.toBotHealth(): BotHealth = BotHealth(
    lastProcessTs = lastProcessTs,
    botStartTs = botStartTs
)
