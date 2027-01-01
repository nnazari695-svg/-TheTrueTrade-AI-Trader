package com.codeskraps.freqdroid.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Helpers for grouping Android system-tray notifications by bot.
 *
 * Each delivered alert is given a per-bot group key so Android visually bundles
 * messages from the same bot together. A summary notification is also posted
 * per bot — this is required for the bundled view to render correctly across
 * Android versions. With `allBots` (Settings → Notifications → One group for all
 * bots, `NtfySettings.groupAllBots`) every bot shares one group and one summary,
 * so the status bar shows a single icon.
 */
object NotificationGrouping {

    private const val GROUP_PREFIX = "freqdroid_bot_"
    private const val ALL_BOTS_GROUP = "freqdroid_all_bots"
    private const val ALL_BOTS_TITLE = "FreqDroid"
    private const val ALL_BOTS_SUMMARY_ID = 999_999

    /** Group key for [botName]: all alerts from the same bot share it, or every bot's with [allBots]. */
    fun groupKey(botName: String, allBots: Boolean): String =
        if (allBots) ALL_BOTS_GROUP else GROUP_PREFIX + botName

    /**
     * Stable per-bot summary notification ID. Derived from the bot name so
     * subsequent summaries from the same bot replace the previous summary
     * rather than stacking up.
     *
     * Range 1_000_000..1_999_999, clear of [messageNotificationId] and of the
     * all-bots summary (999_999).
     */
    fun summaryId(botName: String): Int {
        val base = botName.hashCode() and 0x7FFFFFFF
        return 1_000_000 + (base % 1_000_000)
    }

    /**
     * Per-message notification ID derived from the message's own ID (ntfy id, FCM
     * message id). Per-process counters restarted on every FCM wake or worker run and
     * overwrote unread notifications; a stable ID also makes a re-delivered message
     * replace its earlier card instead of stacking a duplicate.
     */
    fun messageNotificationId(messageKey: String): Int {
        val base = messageKey.hashCode() and 0x7FFFFFFF
        return 2_000_000 + (base % 100_000_000)
    }

    @SuppressLint("MissingPermission")
    fun postSummary(
        context: Context,
        botName: String,
        allBots: Boolean,
        channelId: String,
        smallIconRes: Int,
        pendingIntent: PendingIntent?,
        /** The bot's colour; unused when every bot shares one summary. */
        color: Int? = null
    ) {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasPermission) return

        val summary = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIconRes)
            .setContentTitle(if (allBots) ALL_BOTS_TITLE else botName)
            .setGroup(groupKey(botName, allBots))
            .setGroupSummary(true)
            .setAutoCancel(true)
            .apply { if (!allBots && color != null) setColor(color) }
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .build()

        val id = if (allBots) ALL_BOTS_SUMMARY_ID else summaryId(botName)
        NotificationManagerCompat.from(context).notify(id, summary)
    }
}
