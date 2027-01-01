package com.codeskraps.freqdroid.di

import android.app.Application
import com.codeskraps.freqdroid.R
import com.codeskraps.freqdroid.core.analytics.crash.CrashReporting
import com.codeskraps.freqdroid.core.analytics.usage.analyticsModule
import com.codeskraps.freqdroid.core.local.di.localModule
import com.codeskraps.freqdroid.core.local.driver.AndroidDatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.driver.DatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.secure.AndroidKeystoreSecureStore
import com.codeskraps.freqdroid.core.local.secure.SecureStore
import com.codeskraps.freqdroid.core.notifications.AndroidBotChannelSettings
import com.codeskraps.freqdroid.core.notifications.AndroidNotificationClearer
import com.codeskraps.freqdroid.core.notifications.AndroidNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.BotNotificationColors
import com.codeskraps.freqdroid.core.notifications.di.notificationsModule
import com.codeskraps.freqdroid.core.notifications.di.ntfyHttpClient
import com.codeskraps.freqdroid.core.notifications.fcm.FcmCoordinator
import com.codeskraps.freqdroid.core.notifications.fcm.FcmCrypto
import com.codeskraps.freqdroid.core.notifications.fcm.FcmKeyStore
import com.codeskraps.freqdroid.core.notifications.fcm.FcmNotifier
import com.codeskraps.freqdroid.core.notifications.fcm.FcmRegistrar
import com.codeskraps.freqdroid.core.notifications.fcm.FcmRelayClient
import com.codeskraps.freqdroid.core.notifications.fcm.FirebaseTokenSource
import com.codeskraps.freqdroid.core.remote.di.remoteModule
import com.codeskraps.freqdroid.domain.analytics.ApplyShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.di.domainModule
import com.codeskraps.freqdroid.domain.ntfy.BotChannelSettings
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.feature.backtest.di.backtestModule
import com.codeskraps.freqdroid.feature.bot.di.botModule
import com.codeskraps.freqdroid.feature.common.di.commonModule
import com.codeskraps.freqdroid.feature.dashboard.di.dashboardModule
import com.codeskraps.freqdroid.feature.trade.di.tradeModule
import com.codeskraps.freqdroid.ntfy.BotChannelCoordinator
import com.codeskraps.freqdroid.ntfy.NtfyDeliveryCoordinator
import com.codeskraps.freqdroid.ntfy.NtfyIntentHelper
import com.codeskraps.freqdroid.sync.ProcessAppLifecycle
import com.codeskraps.freqdroid.domain.ntfy.PushWidgetRefresh
import com.codeskraps.freqdroid.widget.WidgetRefreshCoordinator
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.dsl.module
import com.codeskraps.freqdroid.feature.common.lock.newAppLock
import com.codeskraps.freqdroid.feature.common.lock.DeviceAuth
import com.codeskraps.freqdroid.lock.AndroidDeviceAuth
import kotlinx.coroutines.Dispatchers

class FreqDroidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // First, before Koin, so crashes while starting up are reported too; release builds only
        CrashReporting.init(
            this,
            enabled = !com.codeskraps.freqdroid.BuildConfig.DEBUG,
            release = com.codeskraps.freqdroid.BuildConfig.VERSION_NAME,
        )
        // Release builds stay quiet: logs carry bot URLs and ntfy usernames.
        if (com.codeskraps.freqdroid.BuildConfig.DEBUG) Napier.base(DebugAntilog())

        val koin = startKoin {
            androidLogger()
            androidContext(this@FreqDroidApp)
            modules(
                platformModule(),
                analyticsModule(debug = com.codeskraps.freqdroid.BuildConfig.DEBUG),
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
        }.koin

        // Keeps every enabled bot's cache warm while the app is in front.
        koin.get<SyncEngine>()

        // Usage stats wait for the saved Settings → Privacy choice before sending anything.
        koin.get<ApplyShareUsageStatsUseCase>().invoke()
    }

    private fun platformModule() = module {
        single<DatabaseDriverFactory> { AndroidDatabaseDriverFactory(androidContext()) }
        single<SecureStore> { AndroidKeystoreSecureStore(androidContext()) }
        single<NtfySubscriber> {
            AndroidNtfySubscriber(
                context = androidContext(),
                httpClient = get(ntfyHttpClient),
                smallIconRes = R.drawable.ic_notification,
                intentFactory = { requestCode ->
                    NtfyIntentHelper.buildPendingIntent(androidContext(), requestCode)
                },
                groupAllBots = get<NtfySettings>().groupAllBots::value,
                botColor = get<BotNotificationColors>()::colorFor
            )
        }
        single { BotNotificationColors(get()) }
        single<NotificationClearer> { AndroidNotificationClearer(androidContext()) }
        single<BotChannelSettings> { AndroidBotChannelSettings(androidContext()) }
        single(createdAtStart = true) { NtfyDeliveryCoordinator(androidContext(), get()) }
        single(createdAtStart = true) { WidgetRefreshCoordinator(androidContext(), get(), get(), get()) }
        single<PushWidgetRefresh> { get<WidgetRefreshCoordinator>() }
        single(createdAtStart = true) { BotChannelCoordinator(androidContext(), get()) }
        // Built on the main thread: it observes the process lifecycle.
        single<AppLifecycle>(createdAtStart = true) { ProcessAppLifecycle() }
        // App lock: from the start, so it's locked before the first screen and follows the lifecycle.
        single { AndroidDeviceAuth(androidContext()) }
        single<DeviceAuth> { get<AndroidDeviceAuth>() }
        single(createdAtStart = true) { newAppLock(get<DeviceAuth>(), Dispatchers.Main.immediate) }

        // FCM push relay
        single { FcmCrypto() }
        single { FcmKeyStore(androidContext(), get()) }
        single { FcmRelayClient(get(ntfyHttpClient)) }
        single { FcmRegistrar(get<FcmKeyStore>(), get(), FirebaseTokenSource()) }
        single<com.codeskraps.freqdroid.domain.ntfy.FcmStatus> { get<FcmRegistrar>() }
        single {
            FcmNotifier(
                context = androidContext(),
                smallIconRes = R.drawable.ic_notification,
                intentFactory = { requestCode ->
                    NtfyIntentHelper.buildPendingIntent(androidContext(), requestCode)
                },
                groupAllBots = get<NtfySettings>().groupAllBots::value,
                botColor = get<BotNotificationColors>()::colorFor,
            )
        }
        single(createdAtStart = true) { FcmCoordinator(get(), get()) }
    }
}
