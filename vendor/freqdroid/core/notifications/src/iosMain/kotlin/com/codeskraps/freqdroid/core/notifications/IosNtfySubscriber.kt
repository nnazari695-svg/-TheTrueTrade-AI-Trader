package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.NtfyConfig
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.concurrent.AtomicReference
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

class IosNtfySubscriber(
    private val httpClient: HttpClient,
    private val ntfySettings: NtfySettings
) : NtfySubscriber {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val activeJob = AtomicReference<Job?>(null)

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

        activeJob.value = scope.launch {
            byServer.forEach { (serverUrl, entries) ->
                val topics = entries.joinToString(",") { (_, topic, _) -> topic }
                val topicToBot = entries.associate { (_, topic, _) ->
                    topic to configs.first { sanitiseTopic(it.first) == topic }.first
                }
                val config = entries.first().third
                val url = "$serverUrl/$topics/json"
                launch {
                    httpClient.streamNtfy(url, config.username, config.password) { msg ->
                        val botName = topicToBot[msg.topic] ?: msg.topic
                        postNotification(botName, msg)
                        onMessageReceived?.invoke(botName, msg.id, msg.title.ifBlank { botName }, msg.message, msg.topic, msg.priority)
                    }
                }
            }
        }
    }

    private fun postNotification(botName: String, msg: NtfyMessage) {
        val content = UNMutableNotificationContent()
        content.setTitle(msg.title.ifBlank { botName })
        content.setBody(stripMarkdown(msg.message))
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

    override fun stop() {
        var job: Job?
        do {
            job = activeJob.value
        } while (job != null && !activeJob.compareAndSet(job, null))
        job?.cancel()
    }
}
