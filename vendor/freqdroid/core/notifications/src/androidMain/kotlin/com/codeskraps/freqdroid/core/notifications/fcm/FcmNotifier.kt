package com.codeskraps.freqdroid.core.notifications.fcm

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.codeskraps.freqdroid.core.notifications.AndroidNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.BotNotificationChannels
import com.codeskraps.freqdroid.core.notifications.NotificationGrouping
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import io.github.aakira.napier.Napier

/**
 * Builds and posts an Android notification from a decrypted FreqTrade webhook payload.
 *
 * Routes each alert to a per-bot channel via [BotNotificationChannels] so users
 * can adjust importance/sound/mute per bot in system notification settings.
 */
class FcmNotifier(
    private val context: Context,
    private val smallIconRes: Int,
    private val intentFactory: ((requestCode: Int) -> PendingIntent)? = null,
    /** Settings → Notifications → One group for all bots, read for each alert. */
    private val groupAllBots: () -> Boolean = { false },
    /** A bot's colour by name ([com.codeskraps.freqdroid.core.notifications.BotNotificationColors]). */
    private val botColor: (botName: String) -> Int? = { null },
) {


    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(AndroidNtfySubscriber.CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        AndroidNtfySubscriber.CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun show(parsed: FcmParsedPayload, messageKey: String) {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasPermission) {
            Napier.w("FcmNotifier: POST_NOTIFICATIONS not granted, dropping push")
            return
        }

        val id = NotificationGrouping.messageNotificationId(messageKey)
        val pendingIntent = intentFactory?.invoke(id)
        val botName = parsed.botName.ifBlank { DEFAULT_BOT_NAME }
        val urgent = WebhookAlert.isLiquidationWarning(
            message = parsed.body,
            title = parsed.title,
            type = parsed.type
        )
        val allBots = groupAllBots()
        val channelId = BotNotificationChannels.ensureChannelFor(context, botName, urgent, allBots)
        val color = botColor(botName)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIconRes)
            .setContentTitle(parsed.title)
            .setContentText(parsed.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(parsed.body))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply { if (color != null) setColor(color) }
            // Urgent alerts stay out of the bot's group so the summary can't swallow them.
            .apply { if (!urgent) setGroup(NotificationGrouping.groupKey(botName, allBots)) }
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
        if (!urgent) NotificationGrouping.postSummary(
            context = context,
            botName = botName,
            allBots = allBots,
            channelId = channelId,
            smallIconRes = smallIconRes,
            pendingIntent = pendingIntent,
            color = color
        )
    }

    companion object {
        private const val CHANNEL_NAME = "FreqDroid Notifications"
        private const val DEFAULT_BOT_NAME = "FreqDroid"
    }
}
