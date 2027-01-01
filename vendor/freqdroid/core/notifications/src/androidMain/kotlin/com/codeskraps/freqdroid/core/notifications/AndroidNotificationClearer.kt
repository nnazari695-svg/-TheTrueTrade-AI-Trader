package com.codeskraps.freqdroid.core.notifications

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer

class AndroidNotificationClearer(
    private val context: Context
) : NotificationClearer {
    override fun clearAll() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            for (sbn in manager.activeNotifications) {
                if (isFreqDroidAlertChannel(sbn.notification.channelId)) {
                    manager.cancel(sbn.tag, sbn.id)
                }
            }
        } else {
            manager.cancelAll()
        }
    }

    // Matches the per-bot channels, the shared All bots channel (every bot's
    // alerts and their summary while grouped), the generic fallback, and the
    // legacy shared ntfy channel. Excludes the foreground-service channel so
    // the live-delivery service notification stays put. A new alert channel
    // must be added here, or opening Notifications leaves its alerts in the tray.
    private fun isFreqDroidAlertChannel(channelId: String?): Boolean {
        if (channelId == null) return false
        return channelId.startsWith("freqdroid_bot_") ||
            channelId == BotNotificationChannels.ALL_BOTS_CHANNEL_ID ||
            channelId == BotNotificationChannels.GENERIC_CHANNEL_ID ||
            channelId == BotNotificationChannels.LIQUIDATION_CHANNEL_ID ||
            channelId == AndroidNtfySubscriber.CHANNEL_ID
    }
}
