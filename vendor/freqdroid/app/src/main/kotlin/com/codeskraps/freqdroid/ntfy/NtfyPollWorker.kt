package com.codeskraps.freqdroid.ntfy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.codeskraps.freqdroid.R
import com.codeskraps.freqdroid.core.notifications.AndroidNtfySubscriber
import com.codeskraps.freqdroid.core.notifications.BotNotificationChannels
import com.codeskraps.freqdroid.core.notifications.parseArgb
import com.codeskraps.freqdroid.core.notifications.NotificationGrouping
import com.codeskraps.freqdroid.core.notifications.NtfyMessage
import com.codeskraps.freqdroid.core.notifications.di.ntfyHttpClient
import com.codeskraps.freqdroid.core.notifications.sanitiseTopic
import com.codeskraps.freqdroid.core.notifications.stripMarkdown
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import io.ktor.client.HttpClient
import android.app.NotificationChannel
import android.app.NotificationManager
import android.annotation.SuppressLint
import io.ktor.client.request.basicAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import androidx.core.content.edit

/**
 * WorkManager worker that polls ntfy for new messages since the last run.
 * Uses ntfy's `?poll=1&since=<id>` query to fetch only unseen messages.
 * The last-seen message ID is persisted in SharedPreferences so it survives
 * process restarts between scheduled runs.
 */
class NtfyPollWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val ntfySettings: NtfySettings by inject()
    private val botLocalDataSource: BotLocalDataSource by inject()
    private val httpClient: HttpClient by inject(ntfyHttpClient)
    private val notificationLocalDataSource: NotificationLocalDataSource by inject()

    private val prefs by lazy {
        applicationContext.getSharedPreferences("ntfy_poll", Context.MODE_PRIVATE)
    }

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun doWork(): Result {
        ensureNotificationChannel()

        val url = ntfySettings.ntfyUrl.value.trimEnd('/')
        val username = ntfySettings.ntfyUsername.value
        val password = ntfySettings.ntfyPassword.value

        if (url.isBlank()) return Result.success()

        val bots = botLocalDataSource.getEnabledBots()
        if (bots.isEmpty()) return Result.success()

        val topics = bots.mapNotNull { sanitiseTopic(it.name) }
        if (topics.isEmpty()) return Result.success()

        val topicsParam = topics.joinToString(",")
        val sinceKey = "since_${url.hashCode()}_${topicsParam.hashCode()}"
        val lastId = prefs.getString(sinceKey, null)

        val sinceQuery = if (lastId != null) "since=$lastId" else "since=10m"
        val pollUrl = "$url/$topicsParam/json?poll=1&$sinceQuery"

        return try {
            val responseText = httpClient.get(pollUrl) {
                if (username.isNotBlank() && password.isNotBlank()) {
                    basicAuth(username, password)
                }
            }.bodyAsText()

            var newestId: String? = null
            val messages: List<NtfyMessage> = responseText.lines()
                .filter { it.isNotBlank() }
                .mapNotNull { line: String ->
                    runCatching { json.decodeFromString<NtfyMessage>(line) }.getOrNull()
                }
                .filter { msg: NtfyMessage -> msg.event == "message" }
            for (msg in messages) {
                val bot = bots.firstOrNull { b -> sanitiseTopic(b.name) == msg.topic }
                val botName = bot?.name ?: msg.topic
                val botId = bot?.id ?: 0L
                postNotification(botName, botId, msg, parseArgb(bot?.color))
                notificationLocalDataSource.insert(
                    NotificationItem(
                        ntfyId = msg.id,
                        botName = botName,
                        title = msg.title.ifBlank { botName },
                        message = msg.message,
                        topic = msg.topic,
                        priority = msg.priority,
                        receivedAt = System.currentTimeMillis(),
                        type = WebhookAlert.eventType(msg.message, msg.title),
                    )
                )
                newestId = msg.id
            }

            if (newestId != null) {
                prefs.edit { putString(sinceKey, newestId) }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(botName: String, botId: Long, msg: NtfyMessage, color: Int?) {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasPermission) return

        val notifId = NotificationGrouping.messageNotificationId(msg.id)
        val pendingIntent = NtfyIntentHelper.buildPendingIntent(applicationContext, notifId)
        val title = msg.title.ifBlank { botName }
        val body = stripMarkdown(msg.message)
        val urgent = WebhookAlert.isLiquidationWarning(message = msg.message, title = msg.title)
        val allBots = ntfySettings.groupAllBots.value
        val channelId = BotNotificationChannels.ensureChannelFor(applicationContext, botName, urgent, allBots)
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .apply { if (color != null) setColor(color) }
            // Urgent alerts stay out of the bot's group so the summary can't swallow them.
            .apply { if (!urgent) setGroup(NotificationGrouping.groupKey(botName, allBots)) }
            .build()

        NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        if (!urgent) NotificationGrouping.postSummary(
            context = applicationContext,
            botName = botName,
            allBots = allBots,
            channelId = channelId,
            smallIconRes = R.drawable.ic_notification,
            pendingIntent = pendingIntent,
            color = color
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                AndroidNtfySubscriber.CHANNEL_ID,
                "FreqDroid Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}
