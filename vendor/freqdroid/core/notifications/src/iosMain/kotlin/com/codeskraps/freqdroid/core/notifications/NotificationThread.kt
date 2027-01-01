package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import platform.UserNotifications.UNMutableNotificationContent

/**
 * Stacks an ntfy alert in Notification Center as the relay's are
 * (iosApp/NotificationService/NotificationService.swift): one stack per bot, or one for every
 * bot with Settings → Notifications → One group for all bots. Liquidation warnings get no
 * thread, so they aren't folded away.
 */
internal fun UNMutableNotificationContent.setBotThread(botName: String, allBots: Boolean, title: String, message: String) {
    if (WebhookAlert.isLiquidationWarning(message = message, title = title)) return
    setThreadIdentifier(if (allBots) "all-bots" else "bot-$botName")
}
