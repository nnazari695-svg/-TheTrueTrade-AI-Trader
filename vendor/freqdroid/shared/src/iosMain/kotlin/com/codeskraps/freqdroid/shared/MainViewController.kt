package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.core.local.driver.DatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.driver.IosDatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.di.localModule
import com.codeskraps.freqdroid.core.local.secure.IosKeychainSecureStore
import com.codeskraps.freqdroid.core.local.secure.SecureStore
import com.codeskraps.freqdroid.core.notifications.IosNotificationClearer
import com.codeskraps.freqdroid.core.notifications.IosNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.fcm.FcmCoordinator
import com.codeskraps.freqdroid.core.notifications.fcm.FcmRegistrar
import com.codeskraps.freqdroid.core.notifications.fcm.FcmRelayClient
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import com.codeskraps.freqdroid.core.notifications.IosBgPollTask
import com.codeskraps.freqdroid.core.notifications.di.notificationsModule
import com.codeskraps.freqdroid.core.notifications.di.ntfyHttpClient
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import com.codeskraps.freqdroid.core.analytics.usage.analyticsModule
import com.codeskraps.freqdroid.core.remote.di.remoteModule
import com.codeskraps.freqdroid.domain.analytics.ApplyShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.di.domainModule
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLinkStore
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLinkStore
import com.codeskraps.freqdroid.feature.backtest.di.backtestModule
import com.codeskraps.freqdroid.feature.bot.di.botModule
import com.codeskraps.freqdroid.shared.push.IosPushInbox
import com.codeskraps.freqdroid.shared.push.IosPushKeyStore
import com.codeskraps.freqdroid.shared.push.IosPushPlatform
import com.codeskraps.freqdroid.shared.push.IosPushTokenSource
import com.codeskraps.freqdroid.shared.widget.IosWidgetSnapshotWriter
import com.codeskraps.freqdroid.shared.widget.WidgetBridge
import com.codeskraps.freqdroid.feature.common.di.commonModule
import com.codeskraps.freqdroid.feature.dashboard.di.dashboardModule
import com.codeskraps.freqdroid.feature.trade.di.tradeModule
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.usecase.RefreshWidgetsUseCase
import org.koin.core.context.startKoin
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import org.koin.dsl.module
import com.codeskraps.freqdroid.feature.common.lock.newAppLock
import com.codeskraps.freqdroid.feature.common.lock.DeviceAuth
import kotlinx.coroutines.Dispatchers

val sharedBridge = IosBgPollBridge()

/** What the SwiftUI shell follows: bots, deep links, theme (IosShell.kt). */
val shellState = IosShellState()
val widgetBridge = WidgetBridge()

/** [push] is the Swift side of APNs and the shared Keychain (PushPlatform.swift). */
@OptIn(ExperimentalNativeApi::class)
fun initKoin(push: IosPushPlatform) {
    val koinApp = startKoin {
        modules(
            platformModule(push),
            // Debug builds send no usage stats
            analyticsModule(debug = Platform.isDebugBinary),
            domainModule,
            remoteModule,
            localModule,
            notificationsModule,
            commonModule,
            dashboardModule,
            botModule,
            tradeModule,
            backtestModule
        )
    }
    sharedBridge.coordinator = koinApp.koin.get<IosNtfyDeliveryCoordinator>()
    sharedBridge.deepLinkStore = koinApp.koin.get<NtfyDeepLinkStore>()
    sharedBridge.pushInbox = koinApp.koin.get<IosPushInbox>()
    sharedBridge.lifecycle = koinApp.koin.get<MutableAppLifecycle>()
    sharedBridge.engine = koinApp.koin.get<SyncEngine>()
    // Before the first setForeground: keeps every enabled bot's cache warm while the app is in front.
    koinApp.koin.get<SyncEngine>()
    widgetBridge.refreshWidgets = koinApp.koin.get<RefreshWidgetsUseCase>()
    widgetBridge.writer = koinApp.koin.get<IosWidgetSnapshotWriter>()
    widgetBridge.deepLinkStore = koinApp.koin.get<WidgetDeepLinkStore>()

    // Usage stats wait for the saved Settings → Privacy choice before sending anything.
    koinApp.koin.get<ApplyShareUsageStatsUseCase>().invoke()
}

private fun platformModule(push: IosPushPlatform) = module {
    single<DatabaseDriverFactory> { IosDatabaseDriverFactory() }
    single<SecureStore> { IosKeychainSecureStore() }
    single<NtfySubscriber> { IosNtfySubscriber(get(ntfyHttpClient), get()) }
    single<NotificationClearer> { IosNotificationClearer() }
    // Fed by the scene phase through sharedBridge.setForeground.
    single { MutableAppLifecycle() }
    single<AppLifecycle> { get<MutableAppLifecycle>() }
    // App lock: from the start, so it's locked before the first screen; SwiftUI draws its lock screen.
    single<DeviceAuth> { IosDeviceAuth() }
    // Main.immediate: the scene phase reaches it at once, before SwiftUI decides whether to ask.
    single(createdAtStart = true) { newAppLock(get<DeviceAuth>(), Dispatchers.Main.immediate) }
    // Push relay over APNs; the Notification Service Extension decrypts (docs/push-relay.md).
    single { FcmRelayClient(get(ntfyHttpClient)) }
    single { FcmRegistrar(IosPushKeyStore(push), get(), IosPushTokenSource(push)) }
    single<FcmStatus> { get<FcmRegistrar>() }
    single(createdAtStart = true) { FcmCoordinator(get(), get()) }
    single { IosPushInbox(get()) }
    single { IosBgPollTask(get<NtfySettings>(), get<BotLocalDataSource>(), get(ntfyHttpClient), get()) }
    single(createdAtStart = true) {
        IosNtfyDeliveryCoordinator(get(), get()) { active, secs ->
            sharedBridge.onScheduleChangedCallback?.invoke(active, secs)
        }
    }
    single(createdAtStart = true) {
        IosWidgetSnapshotWriter(get<BotLocalDataSource>(), get(), get(), get(), widgetBridge)
    }
}
