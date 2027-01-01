package com.codeskraps.freqdroid.web

import com.codeskraps.freqdroid.domain.alerts.AlertCenter
import com.codeskraps.freqdroid.domain.alerts.AlertPrefs
import com.codeskraps.freqdroid.feature.common.alerts.AlertLinks
import com.codeskraps.freqdroid.feature.common.alerts.AlertToastHost
import com.codeskraps.freqdroid.feature.common.alerts.AlertToasts
import com.codeskraps.freqdroid.feature.common.alerts.BrowserNotifications
import com.codeskraps.freqdroid.feature.common.alerts.alertMessage
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.lock.AppLockGate
import com.codeskraps.freqdroid.feature.common.lock.newAppLock
import kotlinx.coroutines.Dispatchers

import com.codeskraps.freqdroid.feature.bot.main.AppNavigation
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeViewport
import com.codeskraps.freqdroid.core.notifications.WasmJsNotificationClearer
import com.codeskraps.freqdroid.core.notifications.WasmJsNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.di.notificationsModule
import com.codeskraps.freqdroid.core.notifications.fcm.NoOpFcmStatus
import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import com.codeskraps.freqdroid.core.remote.di.remoteModule
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.di.domainModule
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import com.codeskraps.freqdroid.feature.backtest.di.backtestModule
import com.codeskraps.freqdroid.feature.bot.di.botModule
import com.codeskraps.freqdroid.feature.common.di.commonModule
import com.codeskraps.freqdroid.feature.common.ui.App
import com.codeskraps.freqdroid.feature.dashboard.di.dashboardModule
import com.codeskraps.freqdroid.feature.trade.di.tradeModule
import com.codeskraps.freqdroid.domain.datasource.InMemoryBotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.web.local.InMemoryNotificationLocalDataSource
import com.codeskraps.freqdroid.web.local.InMemoryPlotConfigLocalDataSource
import com.codeskraps.freqdroid.web.local.InMemoryTradeLocalDataSource
import com.codeskraps.freqdroid.web.local.BrowserLocalStorage
import com.codeskraps.freqdroid.web.local.WebBotLocalDataSource
import com.codeskraps.freqdroid.web.local.WebCryptoCipher
import com.codeskraps.freqdroid.web.local.WebSecretStore
import com.codeskraps.freqdroid.web.local.WebSettingsLocalDataSource
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.koin.core.context.startKoin
import org.koin.dsl.module

private fun platformModule() = module {
    single<NtfySubscriber> { WasmJsNtfySubscriber() }
    single<NotificationClearer> { WasmJsNotificationClearer() }
    single<FcmStatus> { NoOpFcmStatus() }
    single<BrowserNotifications> { WebBrowserNotifications() }
    // UmamiLib has no Wasm target, and the web app has no crash reporting
    single<UsageStats> { UsageStats.NoOp }
    // Always in front for syncing: a hidden tab's timers are held back by the browser anyway, and
    // the tab refreshes closed trades when it's shown again (start).
    single<AppLifecycle> { MutableAppLifecycle(initial = true) }
    // App lock: the PIN alone, locking when the tab is hidden (TabVisibility).
    single(createdAtStart = true) { newAppLock(device = null, main = Dispatchers.Main, lifecycle = TabVisibility) }
}

/** Whether the tab is showing, for App lock. */
private val TabVisibility = MutableAppLifecycle(initial = isTabVisible())

/**
 * Bots and settings are kept in localStorage and passwords encrypted ([WebSecretStore]), so they
 * survive a reload; trades and stats stay in memory and are fetched again.
 */
private fun webLocalModule(secrets: WebSecretStore) = module {
    single { WebSettingsLocalDataSource(BrowserLocalStorage, secrets) }
    single<SettingsLocalDataSource> { get<WebSettingsLocalDataSource>() }
    single<BotLocalDataSource> {
        val trades = get<InMemoryTradeLocalDataSource>()
        val stats = get<BotStatsCacheLocalDataSource>()
        WebBotLocalDataSource(BrowserLocalStorage, secrets, get()) { id ->
            trades.deleteByBotId(id)
            stats.deleteAllForBot(id)
        }
    }
    single { InMemoryTradeLocalDataSource() }
    single<TradeLocalDataSource> { get<InMemoryTradeLocalDataSource>() }
    single<BotStatsCacheLocalDataSource> { InMemoryBotStatsCacheLocalDataSource() }
    single<NotificationLocalDataSource> { InMemoryNotificationLocalDataSource() }
    single<PlotConfigLocalDataSource> { InMemoryPlotConfigLocalDataSource() }
}

fun main() {
    val scope = MainScope()
    // The stored passwords are decrypted before anything reads them.
    scope.launch {
        val secrets = WebSecretStore(BrowserLocalStorage, WebCryptoCipher.create(), scope)
        secrets.load()
        start(secrets, scope)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun start(secrets: WebSecretStore, scope: CoroutineScope) {
    val koin = startKoin {
        modules(
            platformModule(),
            domainModule,
            remoteModule,
            webLocalModule(secrets),
            notificationsModule,
            commonModule,
            dashboardModule,
            botModule,
            tradeModule,
            backtestModule
        )
    }.koin

    // Built with the app, not by the first page that asks for it: it fetches every enabled bot's
    // data, closed trades included, and a reload starts with none in memory.
    val engine = koin.get<SyncEngine>()
    // Closed trades missed while the browser held back a hidden tab's timers, or the computer slept.
    document.addEventListener("visibilitychange") {
        val visible = isTabVisible()
        TabVisibility.setForeground(visible)
        if (visible) scope.launch { engine.refreshEnabled(listOf(SyncKind.ClosedTrades)) }
    }

    // Alerts (docs/alerts.md): pop-ups in the page, and the browser's notifications while the
    // tab is hidden, if Settings → Alerts turns them on.
    val alertCenter = koin.get<AlertCenter>()
    val alertPrefs = koin.get<AlertPrefs>()
    val toasts = koin.get<AlertToasts>()
    val alertLinks = koin.get<AlertLinks>()
    val browser = koin.get<BrowserNotifications>()
    val uiPrefs = koin.get<UiPrefs>()
    val bots = koin.get<BotLocalDataSource>()
    alertCenter.start()
    scope.launch {
        alertCenter.popups.collect { alert ->
            val enabled = bots.getEnabledBots()
            val bot = enabled.firstOrNull { it.id == alert.botId }
            val message = alertMessage(alert, bot?.name, manyBots = enabled.size > 1, zone = uiPrefs.timeZone.value)
            toasts.show(alert, message, bot?.color)
            if (!isTabVisible() && alertPrefs.browserNotifications.value) {
                browser.show(message.title, message.body) { alertLinks.open(alert) }
            }
        }
    }

    val body = document.body ?: return
    ComposeViewport(body) {
        App {
            // Inside the lock: nothing shows over the PIN.
            AppLockGate {
                AlertToastHost(toasts, onOpen = alertLinks::open) {
                    AppNavigation(maxContentWidth = MAX_CONTENT_WIDTH)
                }
            }
        }
    }
    // index.html shows the icon and "Loading FreqDroid…" while the .wasm files download.
    document.getElementById("loading")?.remove()
}

/** `document.visibilityState`, which kotlinx-browser's Document lacks. */
private fun isTabVisible(): Boolean = js("document.visibilityState === 'visible'")

/**
 * The app's screens were made for a phone: on a wide browser window they'd stretch rows, lists
 * and charts across it. Up to this they fill the space beside the rail; wider, they stay that
 * wide in the middle ([AppNavigation]'s maxContentWidth). Material's "expanded" width: a large
 * tablet's, past which the phone layout stops gaining. Bottom sheets and dialogs size themselves.
 */
private val MAX_CONTENT_WIDTH = 840.dp
