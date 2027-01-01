package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.core.analytics.crash.CrashSettings
import com.codeskraps.freqdroid.domain.crash.CrashScrubber

/**
 * What iosApp/iosApp/CrashReporting.swift needs from Kotlin: the GlitchTip DSN (generated from
 * secrets.properties into :core:analytics) and the shared [CrashScrubber], which Android's
 * CrashReporting runs too. Swift: `CrashReportingBridge.shared.dsn`, `.scrub(text:)`.
 */
object CrashReportingBridge {
    /** Blank turns crash reports off. */
    val dsn: String get() = CrashSettings.DSN

    fun scrub(text: String): String = CrashScrubber.scrub(text)
}
