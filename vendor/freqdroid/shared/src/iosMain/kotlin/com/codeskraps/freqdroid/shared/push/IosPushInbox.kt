package com.codeskraps.freqdroid.shared.push

import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import com.codeskraps.freqdroid.shared.widget.APP_GROUP_SUITE
import io.github.aakira.napier.Napier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

/**
 * Moves relay pushes into the notification inbox.
 *
 * The Notification Service Extension (`iosApp/NotificationService/`) decrypts each push but
 * can't reach the app's database, so it leaves one JSON file per push in the app group's
 * `PushInbox/` folder. This reads them into [NotificationLocalDataSource] and deletes them, when
 * the app comes to the foreground and when a push arrives while it's open. Android's
 * FreqDroidMessagingService inserts directly instead.
 */
class IosPushInbox(private val notifications: NotificationLocalDataSource) {

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    /** What NotificationService.swift writes; keep the two in step. */
    @Serializable
    private data class Entry(
        val id: String,
        val botName: String = "",
        val title: String,
        val message: String,
        val receivedAt: Long,
        /** The webhook's `type`; absent in files from before it was written. */
        val type: String? = null,
    )

    @OptIn(ExperimentalForeignApi::class)
    suspend fun importPending() = mutex.withLock {
        val fm = NSFileManager.defaultManager
        val dir = fm.containerURLForSecurityApplicationGroupIdentifier(APP_GROUP_SUITE)
            ?.URLByAppendingPathComponent(FOLDER)?.path ?: return@withLock
        val names = fm.contentsOfDirectoryAtPath(dir, null)?.filterIsInstance<String>() ?: return@withLock
        var imported = 0
        for (name in names.filter { it.endsWith(".json") }) {
            val path = "$dir/$name"
            val entry = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
                ?.let { runCatching { json.decodeFromString(Entry.serializer(), it) }.getOrNull() }
            if (entry != null) {
                notifications.insert(
                    NotificationItem(
                        ntfyId = "apns-${entry.id}",
                        botName = entry.botName,
                        title = entry.title,
                        message = entry.message,
                        topic = "fcm",
                        priority = 5,
                        receivedAt = entry.receivedAt,
                        type = WebhookAlert.eventType(entry.message, entry.title, entry.type),
                    )
                )
                imported++
            }
            // An unreadable file would be retried forever; the push itself was shown already.
            fm.removeItemAtPath(path, null)
        }
        if (imported > 0) Napier.d("IosPushInbox: imported $imported push(es)")
    }

    private companion object {
        const val FOLDER = "PushInbox"
    }
}
