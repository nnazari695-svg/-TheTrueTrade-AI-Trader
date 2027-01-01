package com.codeskraps.freqdroid.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit

/**
 * Per-bot Android notification channels.
 *
 * Each bot gets its own [NotificationChannel] so users can mute / re-tone /
 * adjust importance for individual bots from the system notification settings,
 * with no in-app UI required beyond a deep-link button.
 *
 * Channels with names that don't survive sanitisation (or arrive with no bot
 * name attached) fall through to a single shared [GENERIC_CHANNEL_ID] so the
 * user still receives the notification under a recognisable label.
 *
 * With Settings → Notifications → One group for all bots (`NtfySettings.groupAllBots`) every
 * bot's alerts go to one [ALL_BOTS_CHANNEL_ID] instead, so one system setting covers them all.
 * The per-bot channels stay, with whatever the user set on them, for when grouping is off.
 */
object BotNotificationChannels {

    private const val ID_PREFIX = "freqdroid_bot_"

    /**
     * Fallback channel used when the bot name is missing or unsanitisable. Has
     * no `freqdroid_bot_` prefix so it can't ever collide with a real per-bot
     * channel ID.
     */
    const val GENERIC_CHANNEL_ID = "freqdroid_generic"
    private const val GENERIC_DISPLAY_NAME = "FreqDroid"

    /**
     * One shared high-importance channel for FreqTrade's `liquidation_warning` (2026.9+), so it
     * heads-up/sounds even when a bot's own channel is muted or quiet. Shared rather than per
     * bot: liquidation alerts are rare and the user wants all of them; the bot name is still
     * in the notification title. No `freqdroid_bot_` prefix, so [reconcile] keeps it.
     */
    const val LIQUIDATION_CHANNEL_ID = "freqdroid_liquidation"
    private const val LIQUIDATION_DISPLAY_NAME = "Liquidation warnings"

    /**
     * The channel every bot's alerts share while they are grouped. No `freqdroid_bot_` prefix,
     * so [reconcile] keeps it.
     */
    const val ALL_BOTS_CHANNEL_ID = "freqdroid_all_bots"
    private const val ALL_BOTS_DISPLAY_NAME = "All bots"

    private const val LEGACY_CHANNEL_ID = "freqdroid_ntfy"

    private const val PREFS_NAME = "freqdroid_channels"
    private const val LEGACY_DELETED_FLAG = "legacy_freqdroid_ntfy_deleted_v1"

    /**
     * Returns the channel ID for [botName] without touching the system. Use
     * when you need the ID to deep-link into channel settings.
     */
    fun channelId(botName: String): String {
        if (botName.isBlank()) return GENERIC_CHANNEL_ID
        val sanitised = sanitiseTopic(botName) ?: return GENERIC_CHANNEL_ID
        return ID_PREFIX + sanitised
    }

    /**
     * Ensures a channel exists for [botName] and returns its ID. Cheap on
     * repeat calls — Android dedups by ID. Display name is (re-)applied each
     * call so a renamed-then-renamed-back bot picks up the latest label.
     */
    fun ensureChannel(context: Context, botName: String): String {
        val id = channelId(botName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            val displayName = if (id == GENERIC_CHANNEL_ID || botName.isBlank()) {
                GENERIC_DISPLAY_NAME
            } else {
                botName
            }
            mgr.createNotificationChannel(
                NotificationChannel(
                    id,
                    displayName,
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        return id
    }

    /**
     * Channel for an incoming alert: [LIQUIDATION_CHANNEL_ID] for a liquidation warning,
     * [ALL_BOTS_CHANNEL_ID] while [allBots] (grouped), otherwise the bot's own channel. Ensures
     * it exists and returns its ID.
     */
    fun ensureChannelFor(
        context: Context,
        botName: String,
        isLiquidationWarning: Boolean,
        allBots: Boolean
    ): String = when {
        isLiquidationWarning -> ensureLiquidationChannel(context)
        allBots -> ensureAllBotsChannel(context)
        else -> ensureChannel(context, botName)
    }

    /** Ensures the [ALL_BOTS_CHANNEL_ID] channel exists and returns its ID. */
    fun ensureAllBotsChannel(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            mgr.createNotificationChannel(
                NotificationChannel(
                    ALL_BOTS_CHANNEL_ID,
                    ALL_BOTS_DISPLAY_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Every bot's alerts while Settings → Notifications → One group for all bots is on"
                }
            )
        }
        return ALL_BOTS_CHANNEL_ID
    }

    private fun ensureLiquidationChannel(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            mgr.createNotificationChannel(
                NotificationChannel(
                    LIQUIDATION_CHANNEL_ID,
                    LIQUIDATION_DISPLAY_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "FreqTrade warns that a futures position is close to liquidation"
                }
            )
        }
        return LIQUIDATION_CHANNEL_ID
    }

    /** Removes the channel for [botName]. The generic fallback is never deleted. */
    fun deleteChannel(context: Context, botName: String) {
        val id = channelId(botName)
        if (id == GENERIC_CHANNEL_ID) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            mgr.deleteNotificationChannel(id)
        }
    }

    /**
     * Deletes the pre-per-bot-channels shared `freqdroid_ntfy` channel exactly
     * once per install. Subsequent calls are no-ops, gated by a flag in
     * [PREFS_NAME].
     */
    fun deleteLegacyChannelOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(LEGACY_DELETED_FLAG, false)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java)
            mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        }
        prefs.edit { putBoolean(LEGACY_DELETED_FLAG, true) }
    }

    /**
     * Removes any per-bot channels whose IDs no longer correspond to a bot in
     * [currentBotNames]. The generic fallback channel is always preserved.
     *
     * Self-healing: covers bot rename and bot delete in one pass without each
     * UI site needing to remember to clean up.
     */
    fun reconcile(context: Context, currentBotNames: List<String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java)
        val keepIds = currentBotNames
            .map { channelId(it) }
            .toMutableSet()
            .apply { add(GENERIC_CHANNEL_ID) }
        mgr.notificationChannels
            .filter { it.id.startsWith(ID_PREFIX) && it.id !in keepIds }
            .forEach { mgr.deleteNotificationChannel(it.id) }
    }
}
