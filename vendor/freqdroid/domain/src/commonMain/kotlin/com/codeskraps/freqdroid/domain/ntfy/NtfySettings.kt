package com.codeskraps.freqdroid.domain.ntfy

import kotlinx.coroutines.flow.StateFlow

/**
 * Settings key for [NtfySettings.groupAllBots]. On iPhone the app also mirrors it into the app
 * group's UserDefaults under the same key, for the Notification Service Extension.
 */
const val GROUP_ALL_BOTS_KEY = "notifications_group_all_bots"

interface NtfySettings {
    val ntfyEnabled: StateFlow<Boolean>
    val ntfyUrl: StateFlow<String>
    val ntfyUsername: StateFlow<String>
    val ntfyPassword: StateFlow<String>
    /** Whether to use a foreground service (SSE) or WorkManager (polling). */
    val ntfyDeliveryMode: StateFlow<NtfyDeliveryMode>
    /** WorkManager poll interval in minutes (15, 30, 60, 120, 180, 240, 360, 480, 600). */
    val ntfyPollIntervalMinutes: StateFlow<Int>
    /**
     * Every bot's alerts in one notification group (Android: one status bar icon and one
     * bundle; iPhone: one stack in Notification Center) instead of a group per bot.
     * Liquidation warnings stay on their own either way.
     */
    val groupAllBots: StateFlow<Boolean>
}
