package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import org.koin.compose.koinInject

/**
 * Whether notifications are on (Settings → Notifications). Off, nothing leads to the
 * notification list: the Bots tab has no 🔔 and the bot's menu greys out Notifications.
 */
@Composable
fun rememberNotificationsEnabled(): Boolean {
    val settings: SettingsRepository = koinInject()
    val ntfyEnabled by settings.ntfyEnabled.collectAsState()
    return ntfyEnabled
}

/**
 * The Bots tab's 🔔: the unread count on it, opening the notification list. Null with
 * notifications off ([rememberNotificationsEnabled]), when the tab shows none.
 */
@Composable
fun rememberNotificationsAction(): ChromeAction? {
    val ntfyEnabled = rememberNotificationsEnabled()
    val notificationDataSource: NotificationLocalDataSource = koinInject()
    val unreadCount by remember(notificationDataSource) { notificationDataSource.observeUnreadCount() }
        .collectAsState(initial = 0L)
    val navigator: AppNavigator = LocalAppNavigator.current
    if (!ntfyEnabled) return null
    return ChromeAction(
        icon = ChromeIcon.Notifications,
        label = "Notifications",
        badge = unreadCount,
        onClick = { navigator.push(AppRoute.Notifications()) }
    )
}
