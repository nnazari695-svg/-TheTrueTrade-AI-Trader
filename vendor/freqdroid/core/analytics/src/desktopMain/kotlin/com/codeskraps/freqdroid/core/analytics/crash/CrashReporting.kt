package com.codeskraps.freqdroid.core.analytics.crash

import com.codeskraps.freqdroid.domain.crash.CrashScrubber
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryOptions

/**
 * Crash reports to GlitchTip through Sentry's JVM SDK, with the same promises and options as
 * Android's (see that `CrashReporting`): only the crash, nothing that points at the user or their
 * bots. [init] runs first in the desktop app's `main`, before Koin; release builds only.
 */
object CrashReporting {

    fun init(enabled: Boolean, release: String) {
        if (!enabled || CrashSettings.DSN.isBlank()) return
        Sentry.init { options -> configure(options, CrashSettings.DSN, release) }
    }
}

/** Sets [dsn] / [release] and switches off everything that could identify the user. */
internal fun configure(options: SentryOptions, dsn: String, release: String) {
    options.dsn = dsn
    options.release = release
    options.isSendDefaultPii = false
    // The JVM SDK sends the computer's host name otherwise.
    options.isAttachServerName = false
    options.maxBreadcrumbs = 0
    options.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { _, _ -> null }
    options.isEnableAutoSessionTracking = false
    options.tracesSampleRate = null
    options.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> scrub(event) }
}

/** No install id, host or device name, breadcrumbs, time zone or language; scrubbed messages. */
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
