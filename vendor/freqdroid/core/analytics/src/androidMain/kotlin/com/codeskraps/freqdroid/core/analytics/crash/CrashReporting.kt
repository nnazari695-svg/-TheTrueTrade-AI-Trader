package com.codeskraps.freqdroid.core.analytics.crash

import android.content.Context
import com.codeskraps.freqdroid.domain.crash.CrashScrubber
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import io.sentry.android.core.SentryAndroidOptions

/**
 * Crash reports to GlitchTip (crash.codeskraps.com, project `freqdroidapp`) through Sentry's
 * Android SDK, as in Public Pool. [init] runs first in `FreqDroidApp.onCreate`, before Koin, so
 * crashes during start-up are caught too; [enabled] comes from there (release builds only), and a
 * blank DSN ([CrashSettings], generated from `secrets.properties` or the environment) also turns
 * it off. The iOS app has its own, in Swift (iosApp/iosApp/CrashReporting.swift), with the same
 * options. See docs/crash-reporting.md.
 *
 * The privacy policy promises that a report never carries a bot's address, name or login, an
 * ntfy topic, a push token or trade data: reports carry only the crash. No breadcrumbs (they
 * record screens, taps and requests), no sessions, screenshots, view hierarchy or tracing, no
 * install id, device name or time zone, and exception messages go through [CrashScrubber].
 */
object CrashReporting {

    fun init(context: Context, enabled: Boolean, release: String) {
        if (!enabled || CrashSettings.DSN.isBlank()) return
        SentryAndroid.init(context) { options -> configure(options, CrashSettings.DSN, release) }
    }
}

/** Sets [dsn] / [release] and switches off everything listed on [CrashReporting]. */
internal fun configure(options: SentryAndroidOptions, dsn: String, release: String) {
    options.dsn = dsn
    options.release = release
    options.isSendDefaultPii = false
    options.maxBreadcrumbs = 0
    options.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { _, _ -> null }
    options.isEnableAutoSessionTracking = false
    options.isAttachScreenshot = false
    options.isAttachViewHierarchy = false
    options.tracesSampleRate = null
    options.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> scrub(event) }
}

/**
 * Edits the event before it's sent: no install id (Sentry puts it on the user and the device) or
 * device name, no breadcrumbs, no time zone or language (hints of where you are) or boot time,
 * scrubbed messages.
 */
internal fun scrub(event: SentryEvent): SentryEvent = event.apply {
    user = null
    serverName = null
    breadcrumbs = null
    contexts.device?.apply {
        id = null
        name = null
        locale = null
        timezone = null
        bootTime = null
    }
    message?.let { message ->
        message.message = message.message?.let(CrashScrubber::scrub)
        message.formatted = message.formatted?.let(CrashScrubber::scrub)
    }
    exceptions?.forEach { exception -> exception.value = exception.value?.let(CrashScrubber::scrub) }
}
