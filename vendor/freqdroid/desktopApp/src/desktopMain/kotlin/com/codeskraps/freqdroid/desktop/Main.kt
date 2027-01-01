package com.codeskraps.freqdroid.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.codeskraps.freqdroid.core.analytics.crash.CrashReporting
import com.codeskraps.freqdroid.core.analytics.usage.APP_VERSION_PROPERTY
import com.codeskraps.freqdroid.core.analytics.usage.analyticsModule
import com.codeskraps.freqdroid.core.local.di.localModule
import com.codeskraps.freqdroid.core.notifications.di.notificationsModule
import com.codeskraps.freqdroid.core.remote.di.remoteModule
import com.codeskraps.freqdroid.domain.alerts.AlertCenter
import com.codeskraps.freqdroid.domain.alerts.AlertPrefs
import com.codeskraps.freqdroid.domain.analytics.ApplyShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.AlertGroup
import com.codeskraps.freqdroid.domain.di.domainModule
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.backtest.di.backtestModule
import com.codeskraps.freqdroid.feature.bot.di.botModule
import com.codeskraps.freqdroid.feature.bot.main.AppNavigation
import com.codeskraps.freqdroid.feature.common.alerts.AlertLinks
import com.codeskraps.freqdroid.feature.common.alerts.AlertToastHost
import com.codeskraps.freqdroid.feature.common.alerts.AlertToasts
import com.codeskraps.freqdroid.feature.common.alerts.PAUSE_HOUR_MS
import com.codeskraps.freqdroid.feature.common.alerts.alertMessage
import com.codeskraps.freqdroid.feature.common.alerts.tomorrowMorning
import com.codeskraps.freqdroid.feature.common.di.commonModule
import com.codeskraps.freqdroid.feature.common.navigation.MenuCommands
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs
import com.codeskraps.freqdroid.feature.common.lock.AppLockGate
import com.codeskraps.freqdroid.feature.common.ui.App
import com.codeskraps.freqdroid.feature.common.util.APP_VERSION_NAME
import com.codeskraps.freqdroid.feature.dashboard.di.dashboardModule
import com.codeskraps.freqdroid.feature.trade.di.tradeModule
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image
import org.koin.core.context.startKoin
import java.awt.AlphaComposite
import java.awt.Desktop
import java.awt.Dimension
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

fun main() {
    // macOS, before AWT starts: the menu bar's app name (a JVM run from Gradle is "MainKt"
    // otherwise), the window frame in the system's light or dark (the app's own choice follows,
    // below), and the tray icon as a template image the menu bar tints for its own light or dark.
    System.setProperty("apple.awt.application.name", "FreqDroid")
    System.setProperty("apple.awt.application.appearance", "system")
    System.setProperty("apple.awt.enableTemplateImages", "true")
    useOwnSkikoCache()

    // Gradle's run sets it (desktopApp/build.gradle.kts); a packaged app is a release.
    val debug = System.getProperty("freqdroid.debug") == "true"
    // First, before Koin, so crashes while starting up are reported too.
    CrashReporting.init(enabled = !debug, release = APP_VERSION_NAME)
    // Release builds stay quiet: logs carry bot URLs and ntfy usernames.
    if (debug) Napier.base(DebugAntilog())
    // For usage stats' app_version: :core:analytics can't see the generated version.
    System.setProperty(APP_VERSION_PROPERTY, APP_VERSION_NAME)

    val trayState = TrayState()
    // Desktops without a tray (GNOME without the AppIndicator extension) can't keep the app
    // running out of sight, so there closing the window quits.
    val hasTray = SystemTray.isSupported()
    val lifecycle = MutableAppLifecycle(initial = true)

    val koin = startKoin {
        modules(
            desktopModule(lifecycle),
            analyticsModule(debug = debug),
            domainModule,
            remoteModule,
            localModule,
            notificationsModule,
            commonModule,
            dashboardModule,
            botModule,
            tradeModule,
            backtestModule,
        )
    }.koin
    // Keeps every enabled bot's cache warm while the window is showing.
    val syncEngine = koin.get<SyncEngine>()
    // Usage stats wait for the saved Settings → Privacy choice before sending anything.
    koin.get<ApplyShareUsageStatsUseCase>().invoke()

    // Alerts (docs/alerts.md): the bots' websockets stay open while the app waits in the tray,
    // and what they say shows as the system's notifications. Without a tray, closing the window
    // quits, so they're pop-ups in the window while it's open, as on the web.
    val alertCenter = koin.get<AlertCenter>()
    val alertPrefs = koin.get<AlertPrefs>()
    val alertLinks = koin.get<AlertLinks>()
    val uiPrefs = koin.get<UiPrefs>()
    val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val trayModel = TrayModel(koin.get(), koin.get(), alertCenter, koin.get(), alertPrefs, koin.get(), background)
    val toasts = koin.get<AlertToasts>()
    val menuCommands = koin.get<MenuCommands>()
    alertCenter.start()
    val bots = koin.get<BotLocalDataSource>()
    background.launch {
        alertCenter.popups.collect { alert ->
            val enabled = bots.getEnabledBots()
            val bot = enabled.firstOrNull { it.id == alert.botId }
            val message = alertMessage(alert, bot?.name, manyBots = enabled.size > 1, zone = uiPrefs.timeZone.value)
            if (hasTray) {
                val type = if (alert.kind.group == AlertGroup.BOT) Notification.Type.Warning else Notification.Type.Info
                trayState.sendNotification(Notification(message.title, message.body, type))
            } else {
                toasts.show(alert, message, bot?.color)
            }
        }
    }
    // macOS only: View → Refresh (⌘R) in the menu bar (below).
    val isMac = System.getProperty("os.name").startsWith("Mac")

    val icon = resourcePainter("icon.png")
    // Android's notification icon: one colour on transparent, as a menu bar or tray wants.
    val trayIcon = resourcePainter("tray.png")
    // With a dot while a bot isn't answering.
    val trayIconDot = trayIconWithDot(resourceBytes("tray.png"))
    // The Dock's (and Windows' taskbar's) icon when run from Gradle; a packaged app has its own.
    if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
        Taskbar.getTaskbar().iconImage = ImageIO.read(resourceBytes("icon.png").inputStream())
    }

    application {
        val windowState = remember { WindowPrefs.restore() }
        var showing by remember { mutableStateOf(true) }

        // In front while the window is open and not minimised: syncing and the bots' websockets
        // run only then, and App lock locks when it leaves.
        LaunchedEffect(windowState) {
            snapshotFlow { showing && !windowState.isMinimized }
                .distinctUntilChanged()
                .collect(lifecycle::setForeground)
        }
        LaunchedEffect(windowState) {
            snapshotFlow { Triple(windowState.size, windowState.position, windowState.placement) }
                .collect { WindowPrefs.save(windowState) }
        }
        // The app menu's Settings… (⌘,): the window back if it was closed to the tray, then Settings.
        DisposableEffect(Unit) {
            val desktop = Desktop.getDesktop().takeIf { Desktop.isDesktopSupported() }
            val prefs = desktop?.takeIf { it.isSupported(Desktop.Action.APP_PREFERENCES) }
            prefs?.setPreferencesHandler {
                showing = true
                menuCommands.send(MenuCommands.Command.OpenSettings)
            }
            onDispose { prefs?.setPreferencesHandler(null) }
        }

        if (hasTray) {
            val tray by trayModel.content.collectAsState()
            val recent by trayModel.recent.collectAsState()
            val alertsOn by alertPrefs.enabled.collectAsState()
            val pausedUntil by alertPrefs.pausedUntil.collectAsState()
            val zone by uiPrefs.timeZone.collectAsState()
            val enabledBots = tray.bots.size
            Tray(
                icon = if (tray.attention) trayIconDot else trayIcon,
                state = trayState,
                tooltip = listOfNotNull("FreqDroid", tray.summary).joinToString(" — "),
                onAction = { showing = true },
                menu = {
                    tray.summary?.let { Item(it, enabled = false, onClick = {}) }
                    if (tray.bots.isNotEmpty()) {
                        Separator()
                        tray.bots.forEach { bot ->
                            Item(bot.line, onClick = { showing = true; alertLinks.open(bot.id) })
                        }
                    }
                    if (alertsOn) {
                        Separator()
                        Menu("Recent alerts", enabled = recent.isNotEmpty()) {
                            recent.take(RECENT_IN_TRAY).forEach { alert ->
                                val name = tray.bots.firstOrNull { it.id == alert.botId }?.name
                                val message = alertMessage(alert, name, manyBots = enabledBots > 1, zone = zone)
                                Item(message.title, onClick = { showing = true; alertLinks.open(alert) })
                            }
                        }
                        if (pausedUntil > currentTimeMillis()) {
                            Item("Resume alerts (paused until ${formatBotTime(pausedUntil, zone)})", onClick = alertPrefs::resume)
                        } else {
                            Menu("Pause alerts") {
                                Item("For an hour", onClick = { alertPrefs.pauseUntil(currentTimeMillis() + PAUSE_HOUR_MS) })
                                Item("Until tomorrow morning", onClick = {
                                    alertPrefs.pauseUntil(tomorrowMorning(currentTimeMillis(), localUtcOffsetMs()))
                                })
                            }
                        }
                    } else {
                        Separator()
                        Item("Turn alerts on", onClick = { alertPrefs.setEnabled(true) })
                    }
                    Separator()
                    Item("Open FreqDroid", onClick = { showing = true })
                    Item("Quit FreqDroid", onClick = ::exitApplication)
                },
            )
        }

        Window(
            onCloseRequest = { if (hasTray) showing = false else exitApplication() },
            state = windowState,
            visible = showing,
            title = "FreqDroid",
            icon = icon,
        ) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT) }
            // macOS's menu bar only: Windows and Linux would get a menu bar inside the window.
            if (isMac) {
                MenuBar {
                    Menu("View") {
                        Item(
                            "Refresh",
                            shortcut = KeyShortcut(Key.R, meta = true),
                            onClick = { background.launch { syncEngine.refreshEnabled(SyncKind.entries) } },
                        )
                    }
                }
            }
            // The macOS title bar in the app's theme (Settings → Theme), not only the system's.
            App(onDarkThemeChange = { dark ->
                window.rootPane.putClientProperty(
                    "apple.awt.windowAppearance",
                    if (dark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua",
                )
            }) {
                // Inside the lock: nothing shows over the PIN. The pop-ups only without a tray.
                AppLockGate {
                    if (hasTray) {
                        AppNavigation(maxContentWidth = MAX_CONTENT_WIDTH)
                    } else {
                        AlertToastHost(toasts, onOpen = alertLinks::open) {
                            AppNavigation(maxContentWidth = MAX_CONTENT_WIDTH)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The packaged Mac app unpacks Skiko's native library into its own cache folder. Skiko's default,
 * `~/.skiko`, is shared by every Compose app and names the copy by version only, while macOS lets a
 * signed app load only libraries signed by its own team: a copy left there by another app, or by
 * Gradle's run, crashed the app at launch. Has to run before anything touches Skia.
 */
private fun useOwnSkikoCache() {
    val packaged = System.getProperty("app.dir") != null // set by Conveyor's launcher
    if (!packaged || !System.getProperty("os.name").orEmpty().startsWith("Mac")) return
    System.setProperty("skiko.data.path", "${System.getProperty("user.home")}/Library/Caches/FreqDroid/skiko")
}

private fun resourceBytes(name: String): ByteArray =
    requireNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream(name)) { "$name missing" }.readBytes()

private fun resourcePainter(name: String) =
    BitmapPainter(Image.makeFromEncoded(resourceBytes(name)).toComposeImageBitmap())

/**
 * The tray icon with a dot in its bottom right corner, cut out from the icon so it reads on its
 * own. One colour, as the icon: macOS tints both as a template image.
 */
private fun trayIconWithDot(png: ByteArray): Painter {
    val icon = ImageIO.read(png.inputStream())
    val size = icon.width
    val image = BufferedImage(size, icon.height, BufferedImage.TYPE_INT_ARGB)
    val dot = size * 0.42
    val x = size - dot
    val y = icon.height - dot
    val ring = size * 0.08
    image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        drawImage(icon, 0, 0, null)
        composite = AlphaComposite.Clear
        fill(java.awt.geom.Ellipse2D.Double(x - ring, y - ring, dot + 2 * ring, dot + 2 * ring))
        composite = AlphaComposite.SrcOver
        color = java.awt.Color.WHITE
        fill(java.awt.geom.Ellipse2D.Double(x, y, dot, dot))
        dispose()
    }
    return image.toPainter()
}

/** How many of the latest alerts the tray's "Recent alerts" lists. */
private const val RECENT_IN_TRAY = 8

/** A phone's width: every screen still fits. */
private const val MIN_WIDTH = 360
private const val MIN_HEIGHT = 560

/**
 * As on the web: past a large tablet's width the phone layouts stop gaining, so they stay that
 * wide in the middle (AppNavigation's maxContentWidth); the wide layouts use the whole window.
 */
private val MAX_CONTENT_WIDTH = 840.dp
