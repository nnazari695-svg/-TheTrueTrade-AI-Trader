package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyConfig
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * App-lifetime singleton that keeps [NtfySubscriber] in sync with the current
 * ntfy settings and bot list. Lives in a [CoroutineScope] independent of any
 * screen, so subscriptions survive navigation events.
 *
 * Only starts the subscriber when [NtfyDeliveryMode.FOREGROUND_SERVICE] is
 * selected. In [NtfyDeliveryMode.WORK_MANAGER] mode the in-process SSE stream
 * is stopped so the WorkManager poller is the sole notification path.
 */
class NtfyOrchestrator(
    private val ntfySubscriber: NtfySubscriber,
    private val botLocalDataSource: BotLocalDataSource,
    private val ntfySettings: NtfySettings,
    private val notificationLocalDataSource: NotificationLocalDataSource
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        combine(
            ntfySettings.ntfyEnabled,
            ntfySettings.ntfyUrl,
            ntfySettings.ntfyUsername,
            ntfySettings.ntfyPassword,
            ntfySettings.ntfyDeliveryMode,
            botLocalDataSource.observeBots()
        ) { args ->
            @Suppress("UNCHECKED_CAST")
            NtfySnapshot(
                enabled      = args[0] as Boolean,
                url          = args[1] as String,
                username     = args[2] as String,
                password     = args[3] as String,
                deliveryMode = args[4] as NtfyDeliveryMode,
                bots         = args[5] as List<Bot>
            )
        }
            .map { it.toSubscriptions() }
            // The bot table emits on any bot edit (order, API URL, bot credentials) and the
            // settings flows re-emit too. Restarting drops the live connection,
            // so only restart when the server, credentials or topics actually changed.
            .distinctUntilChanged()
            .onEach { configs ->
                Napier.d("ntfy orchestrator: subscriptions=${configs?.map { it.first }}")
                ntfySubscriber.stop()
                if (configs != null) {
                    ntfySubscriber.start(configs) { botName, ntfyId, title, message, topic, priority ->
                        saveNotification(botName, ntfyId, title, message, topic, priority)
                    }
                }
            }.launchIn(scope)
    }

    private fun saveNotification(
        botName: String,
        ntfyId: String,
        title: String,
        message: String,
        topic: String,
        priority: Int
    ) {
        scope.launch {
            notificationLocalDataSource.insert(
                NotificationItem(
                    ntfyId = ntfyId,
                    botName = botName,
                    title = title,
                    message = message,
                    topic = topic,
                    priority = priority,
                    receivedAt = currentTimeMillis(),
                    type = WebhookAlert.eventType(message, title),
                )
            )
        }
    }

    /**
     * The effective subscription: (bot name, config) per enabled bot, or null when the live
     * stream should be off. Bot names map to topics; nothing else about a bot matters here.
     */
    private fun NtfySnapshot.toSubscriptions(): List<Pair<String, NtfyConfig>>? {
        if (!enabled || url.isBlank() || deliveryMode != NtfyDeliveryMode.FOREGROUND_SERVICE) return null
        // Sorted by id so a reorder of the bot list is not a change.
        return bots.filter { it.isEnabled }.sortedBy { it.id }.map { bot ->
            bot.name to NtfyConfig(serverUrl = url, username = username, password = password, botId = bot.id)
        }
    }

    private data class NtfySnapshot(
        val enabled: Boolean,
        val url: String,
        val username: String,
        val password: String,
        val deliveryMode: NtfyDeliveryMode,
        val bots: List<Bot>
    )
}
