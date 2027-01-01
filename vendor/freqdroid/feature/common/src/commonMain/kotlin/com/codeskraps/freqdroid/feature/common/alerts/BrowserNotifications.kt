package com.codeskraps.freqdroid.feature.common.alerts

/**
 * The browser's Notification API, for alerts while the web app's tab is hidden. Bound on the web
 * only; Settings → Alerts shows its switch where there is one.
 */
interface BrowserNotifications {
    /** "granted", "denied" or "default" (not asked yet); "unsupported" without the API. */
    fun permission(): String

    /** Asks for permission (only from a click); true once granted. */
    suspend fun requestPermission(): Boolean

    fun show(title: String, body: String, onClick: () -> Unit)
}
