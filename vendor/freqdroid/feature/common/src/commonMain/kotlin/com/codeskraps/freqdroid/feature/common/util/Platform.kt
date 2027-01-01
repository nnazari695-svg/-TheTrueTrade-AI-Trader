package com.codeskraps.freqdroid.feature.common.util

interface Platform {
    val name: String
    val isIos: Boolean get() = false
    val isWeb: Boolean get() = false

    /** The desktop app (macOS, Windows, Linux): no push service, alerts from the bots' websockets. */
    val isDesktop: Boolean get() = false

    /**
     * The desktop has a system tray to keep the app running with its window closed. Not on GNOME
     * without the AppIndicator extension: there closing the window quits. False off the desktop.
     */
    val hasTray: Boolean get() = false

    /**
     * The web app was loaded over https://, so the browser blocks requests to http:// bots
     * (mixed content). Never true on Android or iOS.
     */
    val blocksHttpBots: Boolean get() = false
}

expect fun getPlatform(): Platform
