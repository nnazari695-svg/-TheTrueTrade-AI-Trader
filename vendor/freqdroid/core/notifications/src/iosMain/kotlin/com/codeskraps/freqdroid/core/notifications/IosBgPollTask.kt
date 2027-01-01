package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.basicAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import platform.Foundation.NSUserDefaults
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Performs a single ntfy poll on iOS — mirrors NtfyPollWorker on Android.
 * Fetches new messages since the last-seen ID using ntfy's `?poll=1&since=<id>` API,
 * posts local notifications, and persists the newest ID in NSUserDefaults.
 */
class IosBgPollTask(
    private val ntfySettings: NtfySettings,
    private val botLocalDataSource: BotLocalDataSource,
    private val httpClient: HttpClient,
    private val notificationLocalDataSource: NotificationLocalDataSource
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun performPoll() {
        val url = ntfySettings.ntfyUrl.value.trimEnd('/')
        val username = ntfySettings.ntfyUsername.value
        val password = ntfySettings.ntfyPassword.value

        if (url.isBlank()) return

        val bots = botLocalDataSource.getEnabledBots()
        if (bots.isEmpty()) return

        val topics = bots.mapNotNull { sanitiseTopic(it.name) }
        if (topics.isEmpty()) return

        val topicsParam = topics.joinToString(",")
        val sinceKey = "ntfy_since_${url.hashCode()}_${topicsParam.hashCode()}"
        val lastId = NSUserDefaults.standardUserDefaults.stringForKey(sinceKey)

        val sinceQuery = if (lastId != null) "since=$lastId" else "since=10m"
        val pollUrl = "$url/$topicsParam/json?poll=1&$sinceQuery"

        Napier.d("IosBgPollTask: polling $pollUrl")

        val responseText = httpClient.get(pollUrl) {
            if (username.isNotBlank() && password.isNotBlank()) {
                basicAuth(username, password)
            }
        }.bodyAsText()

        var newestId: String? = null
        val messages: List<NtfyMessage> = responseText.lines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                runCatching { json.decodeFromString<NtfyMessage>(line) }.getOrNull()
            }
            .filter { msg -> msg.event == "message" }

        for (msg in messages) {
            val bot = bots.firstOrNull { b -> sanitiseTopic(b.name) == msg.topic }
            val botName = bot?.name ?: msg.topic
            val botId = bot?.id ?: 0L
            postNotification(botName, botId, msg)
            notificationLocalDataSource.insert(
                NotificationItem(
                    ntfyId = msg.id,
                    botName = botName,
                    title = msg.title.ifBlank { botName },
                    message = msg.message,
                    topic = msg.topic,
                    priority = msg.priority,
                    receivedAt = currentTimeMillis(),
                    type = WebhookAlert.eventType(msg.message, msg.title),
                )
            )
            newestId = msg.id
        }

        if (newestId != null) {
            NSUserDefaults.standardUserDefaults.setObject(newestId, sinceKey)
        }

        Napier.i("IosBgPollTask: delivered ${messages.size} message(s)")
    }

    private fun postNotification(botName: String, botId: Long, msg: NtfyMessage) {
        val content = UNMutableNotificationContent()
        content.setTitle(msg.title.ifBlank { botName })
        content.setBody(stripMarkdown(msg.message))
        content.setUserInfo(mapOf("freqdroid_url" to buildDeepLinkUrl(botId, msg)))
        content.setBotThread(botName, ntfySettings.groupAllBots.value, msg.title, msg.message)

        // Same identifier for the same ntfy message, whichever path delivers it, so a
        // re-delivery replaces the earlier banner instead of stacking a duplicate.
        val requestId = "freqdroid-${msg.id}"
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = requestId,
            content = content,
            trigger = null
        )
        UNUserNotificationCenter.currentNotificationCenter()
            .addNotificationRequest(request) { _ -> }
    }

    private fun buildDeepLinkUrl(botId: Long, msg: NtfyMessage): String {
        // Covers liquidation_warning too: its documented template carries (#{trade_id}).
        val tradeId = WebhookAlert.tradeId(msg.message)
        return if (tradeId != null) {
            "freqdroid://trade_detail?bot_id=$botId&trade_id=$tradeId"
        } else {
            "freqdroid://home"
        }
    }
}
