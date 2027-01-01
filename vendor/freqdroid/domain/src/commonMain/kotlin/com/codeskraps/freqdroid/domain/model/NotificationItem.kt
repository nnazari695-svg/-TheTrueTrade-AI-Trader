package com.codeskraps.freqdroid.domain.model

data class NotificationItem(
    val id: Long = 0,
    val ntfyId: String,
    val botName: String,
    val title: String,
    val message: String,
    val topic: String,
    val priority: Int = 3,
    val receivedAt: Long,
    val isRead: Boolean = false,
    /** FreqTrade's event type (`entry`, `exit_fill`, ...), from `WebhookAlert.eventType`; null when unknown. */
    val type: String? = null,
)
