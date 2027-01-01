package com.codeskraps.freqdroid.feature.common.util

/** External pages the app links to from Settings and the notification setup screen. */
object AppLinks {
    const val WEBSITE = "https://freqdroid.com"
    const val PRIVACY_POLICY = "https://freqdroid.com/privacy/"

    // Notification setup guides (website/content/notifications/)
    const val NOTIFICATIONS_GUIDE = "https://freqdroid.com/notifications/"
    const val NOTIFICATIONS_NTFY = "https://freqdroid.com/notifications/ntfy/"
    /** Push relay setup: FCM on Android, Apple's push service on iPhone. */
    const val NOTIFICATIONS_PUSH = "https://freqdroid.com/notifications/fcm/"
    const val SOURCE_CODE = "https://codeskraps.com/projects/freqdroid/"

    // Credits
    const val FREQTRADE = "https://www.freqtrade.io"
    const val FREQUI = "https://github.com/freqtrade/frequi"
    const val NTFY = "https://ntfy.sh"
}

/** "Version 3.3.1 (31)", for the About row in Settings. */
fun appVersionLabel(name: String = APP_VERSION_NAME, code: Int = APP_VERSION_CODE): String =
    "Version $name ($code)"

/** The host part of [url], e.g. "freqdroid.com" for "https://freqdroid.com/privacy/". */
fun urlHost(url: String): String = url.substringAfter("://").substringBefore('/')
