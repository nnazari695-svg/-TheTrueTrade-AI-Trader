package com.codeskraps.freqdroid.feature.dashboard.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 100

/** Settings key: the [NotificationCategory] names the list hides, comma-separated. */
internal const val HIDDEN_CATEGORIES_KEY = "notification_hidden_categories"

/** Waits between the extra tray clears after an arrival (see init). */
internal val TRAY_RECLEAR_DELAYS_MS = listOf(500L, 1_500L)

class NotificationViewModel(
    private val notificationLocalDataSource: NotificationLocalDataSource,
    private val notificationClearer: NotificationClearer,
    private val botLocalDataSource: BotLocalDataSource,
    private val settings: SettingsLocalDataSource,
) : ViewModel() {

    private val _state = MutableStateFlow(
        NotificationState(hiddenCategories = NotificationCategory.decode(settings.getString(HIDDEN_CATEGORIES_KEY, "")))
    )
    val state: StateFlow<NotificationState> = _state.asStateFlow()

    private var currentOffset = 0

    /**
     * True only while the inbox screen is currently in the foreground (resumed).
     * Gates the auto-clearAll() reaction so that when the app is backgrounded
     * with the inbox in the back stack, new notifications are NOT immediately
     * wiped from the system tray.
     */
    private val isVisible = MutableStateFlow(false)

    init {
        // Track the bot list so the filter chip row can render in BotLocalDataSource order.
        viewModelScope.launch {
            botLocalDataSource.observeBots().collect { bots ->
                _state.update { it.copy(bots = bots) }
            }
        }

        // The type filter's choices. A category appearing or going can change what the list
        // hides (effectiveHidden), so reload when it does.
        viewModelScope.launch {
            notificationLocalDataSource.observeCategories().collect { categories ->
                val before = _state.value.effectiveHidden
                _state.update { it.copy(categories = categories) }
                if (_state.value.effectiveHidden != before) loadFirstPage()
            }
        }

        // While visible, react to new arrivals: refresh the list (so the new
        // item appears with its unread marker) and pull the duplicate from
        // the system tray. Marking-as-read is deferred until onPause so the
        // markers stay visible during the session.
        //
        // The row is stored before the system notification is posted (FCM and
        // the iPhone's willPresent insert first; posting is asynchronous
        // everywhere), so a clear right after the insert runs too early and
        // the tray entry stays. Clear again after short delays to catch it.
        viewModelScope.launch {
            isVisible.collectLatest { visible ->
                if (!visible) return@collectLatest
                notificationLocalDataSource.observeUnreadCount()
                    .filter { it > 0 }
                    .collectLatest {
                        loadFirstPage()
                        notificationClearer.clearAll()
                        for (wait in TRAY_RECLEAR_DELAYS_MS) {
                            delay(wait)
                            notificationClearer.clearAll()
                        }
                    }
            }
        }
    }

    fun onResume() {
        viewModelScope.launch {
            // Pull any system-tray entries first, then load the list (so unread
            // bars are visible), then mark everything currently in the inbox as
            // read so the dashboard badge clears.
            notificationClearer.clearAll()
            loadFirstPage()
            notificationLocalDataSource.markAllRead()
            isVisible.value = true
        }
    }

    fun onPause() {
        isVisible.value = false
        viewModelScope.launch {
            // Items that arrived while the screen was visible were intentionally
            // left unread so the user could see the marker. Clear them now so
            // the badge reflects "you've seen these" once the user navigates away.
            notificationLocalDataSource.markAllRead()
        }
    }

    fun setBotFilter(botName: String?) {
        if (_state.value.selectedBotName == botName) return
        _state.update { it.copy(selectedBotName = botName, notifications = emptyList()) }
        viewModelScope.launch { loadFirstPage() }
    }

    /** Shows or hides one category in the list, and remembers it. */
    fun setCategoryShown(category: NotificationCategory, shown: Boolean) {
        val hidden = _state.value.hiddenCategories.let { if (shown) it - category else it + category }
        setHidden(hidden)
    }

    fun showAllCategories() = setHidden(emptySet())

    private fun setHidden(hidden: Set<NotificationCategory>) {
        if (hidden == _state.value.hiddenCategories) return
        settings.putString(HIDDEN_CATEGORIES_KEY, NotificationCategory.encode(hidden))
        _state.update { it.copy(hiddenCategories = hidden, notifications = emptyList()) }
        viewModelScope.launch { loadFirstPage() }
    }

    private suspend fun loadFirstPage() {
        _state.update { it.copy(isLoading = true) }
        try {
            val page = fetchPage(limit = PAGE_SIZE, offset = 0)
            currentOffset = page.size
            _state.update {
                it.copy(
                    notifications = page,
                    isLoading = false,
                    hasMore = page.size == PAGE_SIZE
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update { it.copy(isLoading = false) }
        }
    }

    fun loadMore() {
        if (_state.value.isLoadingMore || !_state.value.hasMore) return
        loadPage(reset = false)
    }

    /** Returns (botId, tradeId) if the notification message contains a trade reference, or null. */
    suspend fun resolveTradeLink(notification: NotificationItem): Pair<Long, Int>? {
        // Trade events and liquidation_warning alike: the templates carry (#{trade_id}).
        val tradeId = WebhookAlert.tradeId(notification.message) ?: return null
        val bots = botLocalDataSource.getBots()
        val bot = bots.firstOrNull { it.name == notification.botName } ?: return null
        return bot.id to tradeId
    }

    private fun loadPage(reset: Boolean) {
        viewModelScope.launch {
            if (reset) {
                currentOffset = 0
                _state.update { it.copy(isLoading = true) }
            } else {
                _state.update { it.copy(isLoadingMore = true) }
            }
            try {
                val page = fetchPage(limit = PAGE_SIZE, offset = currentOffset)
                currentOffset += page.size
                _state.update { prev ->
                    val combined = if (reset) page else prev.notifications + page
                    prev.copy(
                        notifications = combined,
                        isLoading = false,
                        isLoadingMore = false,
                        hasMore = page.size == PAGE_SIZE
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(isLoading = false, isLoadingMore = false) }
            }
        }
    }

    private suspend fun fetchPage(limit: Int, offset: Int): List<NotificationItem> {
        // The categories now, not the collected ones: the first page can load before they arrive.
        val categories = notificationLocalDataSource.observeCategories().first()
        val hidden = _state.value.copy(categories = categories).effectiveHidden
        return notificationLocalDataSource.getPaged(
            limit = limit,
            offset = offset,
            botName = _state.value.selectedBotName,
            hidden = hidden,
        )
    }
}
