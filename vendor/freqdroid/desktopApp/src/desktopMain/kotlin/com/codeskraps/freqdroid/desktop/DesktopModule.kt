package com.codeskraps.freqdroid.desktop

import com.codeskraps.freqdroid.core.local.driver.DatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.driver.DesktopDatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.secure.DesktopSecureStore
import com.codeskraps.freqdroid.core.local.secure.SecureStore
import com.codeskraps.freqdroid.core.notifications.DesktopNotificationClearer
import com.codeskraps.freqdroid.core.notifications.DesktopNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.fcm.NoOpFcmStatus
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.feature.common.lock.newAppLock
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module

/**
 * What only the desktop provides, as Android's and iPhone's platformModule(): the database and
 * secrets in the user's app-data folder, no ntfy (alerts come from the bots' websockets, shown
 * through the tray: Main.kt), and [lifecycle] fed by the window.
 */
fun desktopModule(lifecycle: MutableAppLifecycle) = module {
    single<DatabaseDriverFactory> { DesktopDatabaseDriverFactory() }
    single<SecureStore> { DesktopSecureStore() }
    single<NtfySubscriber> { DesktopNtfySubscriber() }
    single<NotificationClearer> { DesktopNotificationClearer() }
    // No push service on the desktop: the relay isn't offered.
    single<FcmStatus> { NoOpFcmStatus() }
    single<AppLifecycle> { lifecycle }
    // App lock: the PIN alone (no Touch ID or Windows Hello yet), locked from the start.
    single(createdAtStart = true) { newAppLock(device = null, main = Dispatchers.Main.immediate) }
}
