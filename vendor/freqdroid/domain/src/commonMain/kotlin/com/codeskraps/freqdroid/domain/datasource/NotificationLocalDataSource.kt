package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import kotlinx.coroutines.flow.Flow

interface NotificationLocalDataSource {
    fun observeUnreadCount(): Flow<Long>

    /**
     * Newest first. [botName] null is every bot; notifications in a [hidden] category are
     * left out.
     */
    suspend fun getPaged(
        limit: Int,
        offset: Int,
        botName: String? = null,
        hidden: Set<NotificationCategory> = emptySet(),
    ): List<NotificationItem>

    /** The categories the stored notifications fall in ([NotificationCategory.Other] for untyped ones). */
    fun observeCategories(): Flow<Set<NotificationCategory>>

    suspend fun insert(item: NotificationItem)
    suspend fun markAllRead()
}
