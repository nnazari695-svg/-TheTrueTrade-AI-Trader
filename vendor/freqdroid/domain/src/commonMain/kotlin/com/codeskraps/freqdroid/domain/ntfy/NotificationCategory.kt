package com.codeskraps.freqdroid.domain.ntfy

/**
 * The groups the notification list filters by, built from FreqTrade's webhook event types
 * (`RPCMessageType`), plus `add_fill` and `trim_fill`: a strategy message can carry its own type
 * (`"type": "{msg.kind}"` in the `strategy_msg` template), and these two name a position increase
 * and a partial exit. A notification gets its type from the FCM template's
 * `"type": "{type}"`; one without a type (ntfy, older templates, rows from before the type
 * was stored) is [Other].
 */
enum class NotificationCategory(val label: String, val detail: String, val types: Set<String>) {
    Entries("Entries", "Placed, filled, cancelled", setOf("entry", "entry_fill", "entry_cancel", "add_fill")),
    Exits("Exits", "Placed, filled, cancelled", setOf("exit", "exit_fill", "exit_cancel", "trim_fill")),
    Liquidation("Liquidation warnings", "Futures positions near liquidation", setOf(WebhookAlert.LIQUIDATION_WARNING_TYPE)),
    Protections("Protections", "Pair and global locks", setOf("protection_trigger", "protection_trigger_global")),
    Status("Bot status", "Running, stopped, startup", setOf("status", "startup")),
    Problems("Warnings and errors", "Warnings and exceptions", setOf("warning", "exception")),
    Strategy("Strategy messages", "dp.send_msg() from the strategy", setOf("strategy_msg")),
    Other("Other", "No type, or one FreqDroid doesn't know", emptySet());

    companion object {
        /** Every type a category other than [Other] claims. */
        val KNOWN_TYPES: Set<String> = entries.flatMap { it.types }.toSet()

        fun of(type: String?): NotificationCategory {
            val t = type?.trim()?.lowercase() ?: return Other
            return entries.firstOrNull { t in it.types } ?: Other
        }

        /** Stored as a comma-separated list of names; unknown names are dropped. */
        fun decode(value: String): Set<NotificationCategory> =
            value.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }.toSet()

        fun encode(categories: Set<NotificationCategory>): String =
            categories.sortedBy { it.ordinal }.joinToString(",") { it.name }
    }
}
