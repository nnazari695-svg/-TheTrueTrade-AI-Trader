package com.codeskraps.freqdroid.domain.analytics

/**
 * Anonymous usage stats (Umami at umami.codeskraps.com, `:core:analytics`). Every call returns at
 * once; nothing is sent while Settings → Privacy → Usage stats is off, nor before the saved choice
 * is applied at start-up ([ApplyShareUsageStatsUseCase]).
 *
 * Page names are stable paths without ids ([trackPageView]); event data never carries a bot's
 * name, URL or username, a password, an ntfy topic or server, a webhook URL, a push token, or
 * trade data (pairs, amounts, profits). PRIVACY.md lists what is sent: keep it in step.
 */
interface UsageStats {
    /** A screen was opened: [page] is a stable path such as `bot/chart`. */
    fun trackPageView(page: String)

    /** Something happened on the last page viewed. [data] values: strings, numbers, booleans. */
    fun trackEvent(name: String, data: Map<String, Any?> = emptyMap())

    /** The user's choice (Settings → Privacy → Usage stats); while off, calls are dropped. */
    fun setEnabled(enabled: Boolean)

    /** Web, previews and tests. */
    object NoOp : UsageStats {
        override fun trackPageView(page: String) = Unit
        override fun trackEvent(name: String, data: Map<String, Any?>) = Unit
        override fun setEnabled(enabled: Boolean) = Unit
    }
}
