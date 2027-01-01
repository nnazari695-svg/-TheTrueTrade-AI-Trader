package com.codeskraps.freqdroid.feature.dashboard.notifications

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory

data class NotificationState(
    val notifications: List<NotificationItem> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val bots: List<Bot> = emptyList(),
    /** null = "All" filter; otherwise the bot name to filter by. */
    val selectedBotName: String? = null,
    /** The categories the stored notifications fall in. */
    val categories: Set<NotificationCategory> = emptySet(),
    /** The categories the user turned off, kept in settings (some may have no notifications now). */
    val hiddenCategories: Set<NotificationCategory> = emptySet(),
) {
    /**
     * The type filter is offered once a notification has a type (FCM's `"type": "{type}"`, or a
     * liquidation warning). Until then everything is [NotificationCategory.Other] and there is
     * nothing to choose from.
     */
    val typeFilterAvailable: Boolean
        get() = categories.any { it != NotificationCategory.Other }

    /** What the list leaves out: hidden categories that have notifications, while the filter is offered. */
    val effectiveHidden: Set<NotificationCategory>
        get() = if (typeFilterAvailable) hiddenCategories intersect categories else emptySet()
}
