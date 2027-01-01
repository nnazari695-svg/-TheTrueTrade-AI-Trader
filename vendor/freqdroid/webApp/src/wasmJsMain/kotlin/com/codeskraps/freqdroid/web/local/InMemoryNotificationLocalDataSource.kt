package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class InMemoryNotificationLocalDataSource : NotificationLocalDataSource {
    private val unreadCount = MutableStateFlow(0L)
    private val notifications = mutableListOf<NotificationItem>()

    override fun observeUnreadCount(): Flow<Long> = unreadCount

    private val categories = MutableStateFlow(emptySet<NotificationCategory>())

    override suspend fun getPaged(
        limit: Int,
        offset: Int,
        botName: String?,
        hidden: Set<NotificationCategory>,
    ): List<NotificationItem> =
        notifications
            .filter { (botName == null || it.botName == botName) && NotificationCategory.of(it.type) !in hidden }
            .drop(offset).take(limit)

    override fun observeCategories(): Flow<Set<NotificationCategory>> = categories

    override suspend fun insert(item: NotificationItem) {
        notifications.add(0, item)
        unreadCount.value++
        categories.value += NotificationCategory.of(item.type)
    }

    override suspend fun markAllRead() {
        unreadCount.value = 0
    }
}
