package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import com.codeskraps.freqdroid.core.local.ioDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val MAX_STORED_NOTIFICATIONS = 1000L

class NotificationLocalDataSourceImpl(
    private val database: FreqDroidDatabase
) : NotificationLocalDataSource {

    private val queries get() = database.notificationQueries

    override fun observeUnreadCount(): Flow<Long> =
        queries.unreadCount().asFlow().mapToOne(ioDispatcher)

    override suspend fun getPaged(
        limit: Int,
        offset: Int,
        botName: String?,
        hidden: Set<NotificationCategory>,
    ): List<NotificationItem> = withContext(ioDispatcher) {
        val shown = NotificationCategory.entries - hidden
        queries.selectPaged(
            botName = botName,
            shownTypes = shown.flatMap { it.types },
            showOther = if (NotificationCategory.Other in shown) 1L else 0L,
            knownTypes = NotificationCategory.KNOWN_TYPES,
            limit = limit.toLong(),
            offset = offset.toLong(),
        ).executeAsList().map { it.toDomain() }
    }

    override fun observeCategories(): Flow<Set<NotificationCategory>> =
        queries.selectTypes().asFlow().mapToList(ioDispatcher)
            .map { rows -> rows.map { NotificationCategory.of(it.type) }.toSet() }

    override suspend fun insert(item: NotificationItem): Unit = withContext(ioDispatcher) {
        queries.transaction {
            queries.insert(
                ntfy_id = item.ntfyId,
                bot_name = item.botName,
                title = item.title,
                message = item.message,
                topic = item.topic,
                priority = item.priority.toLong(),
                received_at = item.receivedAt,
                type = item.type,
            )
            queries.pruneOld(MAX_STORED_NOTIFICATIONS)
        }
    }

    override suspend fun markAllRead(): Unit = withContext(ioDispatcher) {
        queries.markAllRead()
    }
}

private fun com.codeskraps.freqdroid.core.local.db.NotificationEntity.toDomain() = NotificationItem(
    id = id,
    ntfyId = ntfy_id,
    botName = bot_name,
    title = title,
    message = message,
    topic = topic,
    priority = priority.toInt(),
    receivedAt = received_at,
    isRead = is_read != 0L,
    type = type,
)
