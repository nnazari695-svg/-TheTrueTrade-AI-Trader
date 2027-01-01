import Foundation
import Sentry
import FreqDroidKit

/// Crash reports to GlitchTip (crash.codeskraps.com, project `freqdroidapp`) through
/// sentry-cocoa, with the options Android's `CrashReporting` (core/analytics/src/androidMain)
/// uses, as in Public Pool. Started first in `iOSApp.init`, before Koin, so crashes during
/// start-up are caught too. Release builds only; a blank DSN (`CrashReportingBridge.dsn`,
/// generated from secrets.properties) also turns it off. See docs/crash-reporting.md.
///
/// The privacy policy promises that a report never carries a bot's address, name or login, an
/// ntfy topic, a push token or trade data: reports carry only the crash. No breadcrumbs, no
/// failed-request events (they carry the bot's URL), no sessions, screenshots, view hierarchy or
/// tracing, no install id, device name, language or time zone, and messages go through the
/// shared `CrashScrubber`.
///
/// Swift rather than Sentry KMP: the Kotlin modules then never link Sentry on iOS, so their
/// tests still run on the iOS simulator.
enum CrashReporting {
    static func start() {
        #if DEBUG
        return
        #else
        let dsn = CrashReportingBridge.shared.dsn
        guard !dsn.isEmpty else { return }
        let release = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String
        SentrySDK.start { options in
            options.dsn = dsn
            options.releaseName = release
            options.sendDefaultPii = false
            options.maxBreadcrumbs = 0
            options.beforeBreadcrumb = { _ in nil }
            options.enableCaptureFailedRequests = false
            options.enableAutoSessionTracking = false
            options.attachScreenshot = false
            options.attachViewHierarchy = false
            options.tracesSampleRate = nil
            options.beforeSend = { event in scrub(event) }
        }
        #endif
    }

    /// Contexts that hint at where the phone is, or identify it, and their keys to drop.
    private static let placeHints: [String: Set<String>] = [
        "device": ["id", "locale", "timezone", "boot_time", "name"],
        "culture": ["locale", "timezone", "calendar", "display_name"],
    ]

    /// Edits the event before it's sent, as Android's `scrub` does.
    static func scrub(_ event: Event) -> Event {
        event.user = nil
        event.serverName = nil
        event.breadcrumbs = nil
        if let context = event.context {
            var cleaned = context
            for (name, keys) in placeHints {
                cleaned[name] = cleaned[name]?.filter { !keys.contains($0.key) }
            }
            event.context = cleaned
        }
        if let formatted = event.message?.formatted {
            event.message = SentryMessage(formatted: CrashReportingBridge.shared.scrub(text: formatted))
        }
        event.exceptions?.forEach { exception in
            // Optional since sentry-cocoa 9.
            if let value = exception.value {
                exception.value = CrashReportingBridge.shared.scrub(text: value)
            }
        }
        return event
    }
}
