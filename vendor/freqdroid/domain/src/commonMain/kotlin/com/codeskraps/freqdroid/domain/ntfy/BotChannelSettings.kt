package com.codeskraps.freqdroid.domain.ntfy

/**
 * Opens the system notification settings for a bot's own channel (Android: Settings → Apps →
 * FreqDroid → Notifications → the bot), creating the channel first so the page shows its row.
 * Bound on Android only, by `:app`; iPhone and web have no per-bot system channel.
 */
interface BotChannelSettings {
    fun open(botName: String)

    /** The same for the one channel every bot shares while alerts are grouped for all bots. */
    fun openAllBots()
}
