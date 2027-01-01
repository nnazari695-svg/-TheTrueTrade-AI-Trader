package com.codeskraps.freqdroid.web

import com.codeskraps.freqdroid.feature.common.alerts.BrowserNotifications
import kotlinx.coroutines.await
import kotlin.js.JsString
import kotlin.js.Promise

/** The browser's Notification API, for alerts while the tab is hidden (docs/alerts.md). */
internal class WebBrowserNotifications : BrowserNotifications {
    override fun permission(): String = notificationPermission()

    override suspend fun requestPermission(): Boolean {
        if (notificationPermission() == "unsupported") return false
        return requestNotificationPermission().await<JsString>().toString() == "granted"
    }

    override fun show(title: String, body: String, onClick: () -> Unit) {
        if (notificationPermission() == "granted") showNotification(title, body, onClick)
    }
}

private fun notificationPermission(): String =
    js("typeof Notification === 'undefined' ? 'unsupported' : Notification.permission")

private fun requestNotificationPermission(): Promise<JsString> = js("Notification.requestPermission()")

/** One notification with the app's icon; a click brings the tab forward and opens what it's about. */
private fun showNotification(title: String, body: String, onClick: () -> Unit): Unit = js(
    """{
        const n = new Notification(title, { body: body, icon: 'icons/icon-192.png' });
        n.onclick = () => { window.focus(); onClick(); n.close(); };
    }"""
)
