package com.codeskraps.freqdroid.core.notifications.settings

import com.codeskraps.freqdroid.domain.ntfy.GROUP_ALL_BOTS_KEY
import platform.Foundation.NSUserDefaults

// The app group the extension shares (iosApp/NotificationService/NotificationService.entitlements).
private const val APP_GROUP_SUITE = "group.com.codeskraps.freqdroid"

internal actual fun shareGroupAllBots(enabled: Boolean) {
    NSUserDefaults(suiteName = APP_GROUP_SUITE).setBool(enabled, forKey = GROUP_ALL_BOTS_KEY)
}
