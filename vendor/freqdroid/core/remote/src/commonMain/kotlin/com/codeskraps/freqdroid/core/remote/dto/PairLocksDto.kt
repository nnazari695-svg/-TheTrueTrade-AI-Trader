package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PairLockDto(
    @SerialName("id") val id: Int = 0,
    @SerialName("pair") val pair: String = "",
    @SerialName("lock_time") val lockTime: String = "",
    @SerialName("lock_timestamp") val lockTimestamp: Long = 0L,
    @SerialName("lock_end_time") val lockEndTime: String = "",
    @SerialName("lock_end_timestamp") val lockEndTimestamp: Long = 0L,
    @SerialName("reason") val reason: String = "",
    @SerialName("side") val side: String = "*",
    @SerialName("active") val active: Boolean = true
)

/** One entry of `POST /locks` (LocksPayload in api_schemas.py). [until] is ISO 8601 with a zone. */
@Serializable
data class LockPayloadDto(
    @SerialName("pair") val pair: String,
    @SerialName("side") val side: String = "*",
    @SerialName("until") val until: String,
    @SerialName("reason") val reason: String? = null
)

@Serializable
data class PairLocksResponseDto(
    @SerialName("lock_count") val lockCount: Int = 0,
    @SerialName("locks") val locks: List<PairLockDto> = emptyList()
)
