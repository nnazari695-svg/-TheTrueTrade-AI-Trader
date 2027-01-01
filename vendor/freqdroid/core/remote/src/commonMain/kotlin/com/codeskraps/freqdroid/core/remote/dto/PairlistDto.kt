package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WhitelistDto(
    @SerialName("whitelist") val whitelist: List<String> = emptyList(),
    @SerialName("length") val whitelistLength: Int = 0,
    @SerialName("method") val method: List<String> = emptyList()
)

@Serializable
data class BlacklistDto(
    @SerialName("blacklist") val blacklist: List<String> = emptyList(),
    @SerialName("blacklist_expanded") val blacklistExpanded: List<String> = emptyList(),
    @SerialName("length") val length: Int = 0,
    @SerialName("method") val method: List<String> = emptyList(),
    @SerialName("errors") val errors: kotlinx.serialization.json.JsonElement? = null
)

@Serializable
data class BlacklistAddPayload(
    @SerialName("blacklist") val blacklist: List<String>
)
