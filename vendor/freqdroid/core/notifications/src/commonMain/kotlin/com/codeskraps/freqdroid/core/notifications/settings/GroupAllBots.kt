package com.codeskraps.freqdroid.core.notifications.settings

/**
 * Hands Settings → Notifications → "One group for all bots" to whatever posts notifications
 * outside the app's process. iPhone: the app group's UserDefaults, which the Notification
 * Service Extension reads. Android reads the setting itself; web has no notifications.
 */
internal expect fun shareGroupAllBots(enabled: Boolean)
