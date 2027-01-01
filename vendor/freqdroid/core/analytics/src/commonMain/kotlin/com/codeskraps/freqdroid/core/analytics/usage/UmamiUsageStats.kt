package com.codeskraps.freqdroid.core.analytics.usage

import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.umamilib.UmamiConfig
import com.codeskraps.umamilib.UmamiLogger
import com.codeskraps.umamilib.domain.UmamiAnalytics
import io.github.aakira.napier.Napier
import org.koin.core.module.Module

/** [UsageStats] on UmamiLib, which queues, batches and retries on its own worker. */
internal class UmamiUsageStats(private val umami: UmamiAnalytics) : UsageStats {
    override fun trackPageView(page: String) = umami.trackPageView(page)
    override fun trackEvent(name: String, data: Map<String, Any?>) = umami.trackEvent(name, data)
    override fun setEnabled(enabled: Boolean) = umami.setEnabled(enabled)
}

/**
 * Usage stats go to Umami website "FreqDroid app" (`com.codeskraps.freqdroid`) on
 * umami.codeskraps.com, apart from the freqdroid.com website's. Debug builds get a blank website
 * id, which makes Umami.create return UmamiAnalytics.NoOp: testing never shows up in Umami.
 * Nothing is sent before the app applies the user's saved Settings choice (waitForConsent). No
 * install id goes out (UmamiLib 1.0.1+, linkSessions off): its first call is an identify with the
 * app version only, as the privacy policy says.
 */
internal fun umamiConfig(debug: Boolean, baseUrl: String = UMAMI_BASE_URL) = UmamiConfig(
    websiteId = if (debug) "" else UMAMI_WEBSITE_ID,
    baseUrl = baseUrl,
    hostname = "com.codeskraps.freqdroid",
    appName = "FreqDroid",
    waitForConsent = true,
)

internal const val UMAMI_WEBSITE_ID = "00dabb6f-6061-47e8-a971-3eb3f6ca67c2"
internal const val UMAMI_BASE_URL = "https://umami.codeskraps.com"

/** Failed or rejected sends show up only here; release builds have no Napier output. */
internal val umamiLogger = UmamiLogger { message, error -> Napier.w("Umami: $message", error) }

/**
 * Binds [UsageStats] to Umami. [debug] builds send nothing. Android needs the application context
 * (`androidContext()`), so each platform makes the client.
 */
expect fun analyticsModule(debug: Boolean): Module
