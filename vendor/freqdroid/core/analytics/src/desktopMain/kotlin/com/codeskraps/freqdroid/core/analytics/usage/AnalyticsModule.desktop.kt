package com.codeskraps.freqdroid.core.analytics.usage

import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.umamilib.Umami
import com.codeskraps.umamilib.createDesktop
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The system property the desktop app sets to its versionName before starting Koin: a JVM app
 * has no bundle or package manager to read it from, and this module can't see `:feature:common`'s
 * generated version.
 */
const val APP_VERSION_PROPERTY = "freqdroid.version"

/** UmamiLib's desktop factory; no install id store, as linkSessions is off. */
actual fun analyticsModule(debug: Boolean): Module = module {
    single<UsageStats> {
        val version = System.getProperty(APP_VERSION_PROPERTY)?.takeIf { it.isNotBlank() } ?: "unknown"
        UmamiUsageStats(Umami.createDesktop(config = umamiConfig(debug), appVersion = version, logger = umamiLogger))
    }
}
