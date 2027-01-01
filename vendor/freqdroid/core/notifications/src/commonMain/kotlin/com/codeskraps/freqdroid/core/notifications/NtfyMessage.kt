package com.codeskraps.freqdroid.core.notifications

import kotlinx.serialization.Serializable

@Serializable
data class NtfyMessage(
    val id: String = "",
    val event: String = "",
    /** Unix seconds; set on every event, including open and keepalive. */
    val time: Long = 0,
    val topic: String = "",
    val message: String = "",
    val title: String = "",
    val tags: List<String> = emptyList(),
    val priority: Int = 3
)
