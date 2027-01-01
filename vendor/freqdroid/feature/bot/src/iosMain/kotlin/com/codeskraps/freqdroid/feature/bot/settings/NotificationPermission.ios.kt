package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Asks iOS for permission to show notifications (only the first call shows the prompt; iOS
 * remembers the answer). Without it iOS shows none of FreqDroid's notifications, ntfy or push,
 * and doesn't run the push relay's Notification Service Extension either.
 */
@Composable
actual fun rememberNotificationPermissionRequester(): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge
    ) { _, _ -> }
}
