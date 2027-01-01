package com.codeskraps.freqdroid.domain.ntfy

data class NtfyConfig(
    val serverUrl: String,
    val username: String = "",
    val password: String = "",
    val botId: Long = 0L
)
