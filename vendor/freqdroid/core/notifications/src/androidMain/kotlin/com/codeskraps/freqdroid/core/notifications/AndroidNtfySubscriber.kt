package com.codeskraps.freqdroid.core.notifications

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
import com.codeskraps.freqdroid.domain.ntfy.NtfyConfig
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * @param smallIconRes   Resource ID for the notification small icon. Should be a
 *   white-on-transparent drawable (monochrome). Defaults to the system info icon.
 * @param intentFactory  Optional factory for building the tap [PendingIntent] for each
 *   notification. Receives (requestCode). If null, tapping opens the app home.
 */
class AndroidNtfySubscriber(
    private val context: Context,
    private val httpClient: HttpClient,
    private val smallIconRes: Int = android.R.drawable.ic_dialog_info,
    private val intentFactory: ((requestCode: Int) -> PendingIntent)? = null,
    /** Settings → Notifications → One group for all bots, read for each alert. */
    private val groupAllBots: () -> Boolean = { false },
    /** A bot's colour by name ([BotNotificationColors]). */
    private val botColor: (botName: String) -> Int? = { null }
) : NtfySubscriber {

    companion object {
        /** Legacy shared channel — kept so historic notifications remain valid;
         *  new posts route to per-bot channels via [BotNotificationChannels]. */
        const val CHANNEL_ID = "freqdroid_ntfy"
        private const val CHANNEL_NAME = "FreqDroid Notifications"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJob = AtomicReference<Job?>(null)

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun start(
        configs: List<Pair<String, NtfyConfig>>,
        onMessageReceived: ((botName: String, ntfyId: String, title: String, message: String, topic: String, priority: Int) -> Unit)?
    ) {
        stop()
        // Group by server URL so each server gets one combined multi-topic connection,
        // avoiding the per-visitor subscriber rate limit on ntfy.
        val byServer = configs
            .mapNotNull { (botName, config) ->
                val topic = sanitiseTopic(botName) ?: return@mapNotNull null
                Triple(config.serverUrl.trimEnd('/'), topic, config)
            }
            .groupBy { (serverUrl, _, _) -> serverUrl }

        activeJob.set(scope.launch {
            byServer.forEach { (serverUrl, entries) ->
                val topics = entries.joinToString(",") { it.second }
                val topicToConfig: Map<String, Pair<String, NtfyConfig>> = entries.associate { entry ->
                    val topic = entry.second
                    val botName = configs.first { sanitiseTopic(it.first) == topic }.first
                    topic to (botName to entry.third)
                }
                val config = entries.first().third
                val url = "$serverUrl/$topics/json"
                launch {
                    httpClient.streamNtfy(url, config.username, config.password) { msg ->
                        val (botName, botConfig) = topicToConfig[msg.topic]
                            ?: (msg.topic to config)
                        postNotification(botName, botConfig.botId, msg)
                        onMessageReceived?.invoke(botName, msg.id, msg.title.ifBlank { botName }, msg.message, msg.topic, msg.priority)
                    }
                }
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(botName: String, botId: Long, msg: NtfyMessage) {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasPermission) return

        val id = NotificationGrouping.messageNotificationId(msg.id)
        val pendingIntent = intentFactory?.invoke(id)
        val title = msg.title.ifBlank { botName }
        val body = stripMarkdown(msg.message)
        val urgent = WebhookAlert.isLiquidationWarning(message = msg.message, title = msg.title)
        val allBots = groupAllBots()
        val channelId = BotNotificationChannels.ensureChannelFor(context, botName, urgent, allBots)
        val color = botColor(botName)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIconRes)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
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

    override fun stop() {
        activeJob.getAndSet(null)?.cancel()
    }
}
