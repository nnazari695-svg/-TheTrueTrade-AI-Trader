package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import platform.UserNotifications.UNUserNotificationCenter

class IosNotificationClearer : NotificationClearer {
    override fun clearAll() {
        UNUserNotificationCenter.currentNotificationCenter()
            .removeAllDeliveredNotifications()
    }
}
