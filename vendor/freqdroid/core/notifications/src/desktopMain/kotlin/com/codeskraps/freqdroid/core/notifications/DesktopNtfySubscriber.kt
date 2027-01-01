package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.NtfyConfig
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber

/**
 * No ntfy on the desktop: it hears its bots itself, over their websockets, and shows alerts
 * through the tray (docs/alerts.md). Settings doesn't offer ntfy there.
 */
class DesktopNtfySubscriber : NtfySubscriber {
    override fun start(
        configs: List<Pair<String, NtfyConfig>>,
        onMessageReceived: ((botName: String, ntfyId: String, title: String, message: String, topic: String, priority: Int) -> Unit)?
    ) = Unit

    override fun stop() = Unit
}

/** A tray notification can't be taken back once shown; the OS's notification centre clears them. */
class DesktopNotificationClearer : NotificationClearer {
    override fun clearAll() = Unit
}
