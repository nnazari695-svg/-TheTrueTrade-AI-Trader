package com.codeskraps.freqdroid.core.analytics.usage

import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.umamilib.Umami
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSBundle

/**
 * UmamiLib's member `Umami.create(config, …)` wins over its iOS extension of the same name, so
 * the app version is passed here (the extension would read it from the bundle the same way). No
 * install id store: linkSessions is off.
 */
actual fun analyticsModule(debug: Boolean): Module = module {
    single<UsageStats> {
        val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString")?.toString() ?: "unknown"
        UmamiUsageStats(Umami.create(config = umamiConfig(debug), appVersion = version, logger = umamiLogger))
    }
}
