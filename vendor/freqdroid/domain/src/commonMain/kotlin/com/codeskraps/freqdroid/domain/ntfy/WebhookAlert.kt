package com.codeskraps.freqdroid.domain.ntfy

/**
 * Classifies incoming FreqTrade webhook notifications (ntfy or FCM). Shared by the Android
 * notifiers, the iOS poller and the in-app notification list, so a message is treated the
 * same way whichever path delivered it.
 *
 * Only the rendered text reaches the app (ntfy `raw` format carries no event type), so the
 * documented templates (website/content/notifications) put the markers in the text:
 * `(#{trade_id})` for deep links, and a body starting "Liquidation warning" for
 * FreqTrade 2026.9's `liquidation_warning` event. FCM templates can also add a literal
 * `"type": "liquidation_warning"`.
 */
object WebhookAlert {

    const val LIQUIDATION_WARNING_TYPE = "liquidation_warning"

    private val TRADE_ID_REGEX = Regex("""#(\d+)""")
    private val LIQUIDATION_REGEX = Regex("""liquidation[ _]warning""", RegexOption.IGNORE_CASE)

    /** The trade a notification refers to, from the first `#<number>` in its text. */
    fun tradeId(message: String): Int? =
        TRADE_ID_REGEX.find(message)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * True for a `liquidation_warning` alert: an explicit [type], or "Liquidation warning"
     * in the title or body (markdown and emoji around it are fine).
     */
    fun isLiquidationWarning(message: String, title: String? = null, type: String? = null): Boolean {
        if (type.equals(LIQUIDATION_WARNING_TYPE, ignoreCase = true)) return true
        return LIQUIDATION_REGEX.containsMatchIn(message) ||
            (title != null && LIQUIDATION_REGEX.containsMatchIn(title))
    }

    /**
     * The FreqTrade event type to store with a notification: the template's `type`
     * (lowercased), else `liquidation_warning` when the text says so, else null.
     */
    fun eventType(message: String, title: String? = null, type: String? = null): String? {
        type?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { return it }
        return if (isLiquidationWarning(message, title)) LIQUIDATION_WARNING_TYPE else null
    }
}
