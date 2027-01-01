package com.codeskraps.freqdroid.feature.common.util

import kotlin.test.Test
import kotlin.test.assertEquals

class AppLinksTest {

    @Test
    fun websiteAndPrivacyPolicyUrls() {
        assertEquals("https://freqdroid.com", AppLinks.WEBSITE)
        assertEquals("https://freqdroid.com/privacy/", AppLinks.PRIVACY_POLICY)
        assertEquals("https://freqdroid.com/notifications/", AppLinks.NOTIFICATIONS_GUIDE)
        assertEquals("https://freqdroid.com/notifications/ntfy/", AppLinks.NOTIFICATIONS_NTFY)
        assertEquals("https://freqdroid.com/notifications/fcm/", AppLinks.NOTIFICATIONS_PUSH)
    }

    @Test
    fun hostOfLinks() {
        assertEquals("freqdroid.com", urlHost(AppLinks.WEBSITE))
        assertEquals("freqdroid.com", urlHost(AppLinks.PRIVACY_POLICY))
    }

    @Test
    fun versionLabelShowsNameAndCode() {
        assertEquals("Version 3.3.1 (31)", appVersionLabel("3.3.1", 31))
        assertEquals("Version $APP_VERSION_NAME ($APP_VERSION_CODE)", appVersionLabel())
    }
}
