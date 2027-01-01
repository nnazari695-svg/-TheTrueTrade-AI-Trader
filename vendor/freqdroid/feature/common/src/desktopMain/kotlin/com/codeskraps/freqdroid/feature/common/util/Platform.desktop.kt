package com.codeskraps.freqdroid.feature.common.util

/** macOS, Windows or Linux on the JVM: "Mac OS X 15.2", "Windows 11 10.0", "Linux 6.8.0". */
class DesktopPlatform : Platform {
    override val name: String = "${System.getProperty("os.name")} ${System.getProperty("os.version")}"
    override val isDesktop: Boolean = true
    override val hasTray: Boolean get() = java.awt.SystemTray.isSupported()
}

actual fun getPlatform(): Platform = DesktopPlatform()
