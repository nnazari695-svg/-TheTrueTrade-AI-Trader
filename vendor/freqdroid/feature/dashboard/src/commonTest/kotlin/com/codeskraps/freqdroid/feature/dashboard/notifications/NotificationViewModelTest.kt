package com.codeskraps.freqdroid.feature.dashboard.notifications

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import com.codeskraps.freqdroid.domain.ntfy.NotificationClearer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** The system tray: entries posted by the app, emptied by clearAll(). */
    private class Tray : NotificationClearer {
        val entries = mutableSetOf<String>()
        override fun clearAll() = entries.clear()
    }

    private class Inbox : NotificationLocalDataSource {
        val items = mutableListOf<NotificationItem>()
        val unread = MutableStateFlow(0L)
        override fun observeUnreadCount(): Flow<Long> = unread
        val categories = MutableStateFlow(emptySet<NotificationCategory>())
        override suspend fun getPaged(
            limit: Int,
            offset: Int,
            botName: String?,
            hidden: Set<NotificationCategory>,
        ) = items
            .filter { (botName == null || it.botName == botName) && NotificationCategory.of(it.type) !in hidden }
            .drop(offset).take(limit)
        override fun observeCategories(): Flow<Set<NotificationCategory>> = categories
        override suspend fun insert(item: NotificationItem) {
            items += item
            unread.value += 1
            categories.value += NotificationCategory.of(item.type)
        }
        override suspend fun markAllRead() {
            unread.value = 0
        }
    }

    private class Settings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private class NoBots : BotLocalDataSource {
        override fun observeBots(): Flow<List<Bot>> = flowOf(emptyList())
        override suspend fun getBots() = emptyList<Bot>()
        override suspend fun getEnabledBots() = emptyList<Bot>()
        override suspend fun getBotById(id: Long): Bot? = null
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot) = 0L
        override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
        override suspend fun deleteBot(id: Long) = Unit
        override suspend fun hasBots() = false
        override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
        override suspend fun updateBotName(id: Long, name: String) = Unit
        override suspend fun updateBot(bot: Bot) = Unit
    }

    private fun item(id: String, type: String? = null) = NotificationItem(
        ntfyId = id, botName = "bot", title = "t", message = "m",
        topic = "fcm", priority = 3, receivedAt = 0L, type = type
    )

    /** What FCM does: store the row, then post the tray entry, which lands a little later. */
    private suspend fun TestScope.arrive(inbox: Inbox, tray: Tray, id: String, postLagMs: Long = 100) {
        inbox.insert(item(id))
        advanceTimeBy(postLagMs)
        tray.entries += id
    }

    @Test
    fun arrivalWhileOpenLeavesTheTrayEmpty() = runTest(dispatcher) {
        val inbox = Inbox()
        val tray = Tray()
        val model = NotificationViewModel(inbox, tray, NoBots(), Settings())
        model.onResume()
        advanceUntilIdle()

        arrive(inbox, tray, "a")
        advanceUntilIdle()

        assertTrue(tray.entries.isEmpty(), "tray still has ${tray.entries}")
        assertEquals(listOf("a"), model.state.value.notifications.map { it.ntfyId })
        assertEquals(1L, inbox.unread.value, "stays unread while the screen is open")
    }

    @Test
    fun secondArrivalDuringTheReclearsIsClearedToo() = runTest(dispatcher) {
        val inbox = Inbox()
        val tray = Tray()
        val model = NotificationViewModel(inbox, tray, NoBots(), Settings())
        model.onResume()
        advanceUntilIdle()

        arrive(inbox, tray, "a")
        advanceTimeBy(200)
        arrive(inbox, tray, "b", postLagMs = 300)
        advanceUntilIdle()

        assertTrue(tray.entries.isEmpty(), "tray still has ${tray.entries}")
    }

    @Test
    fun arrivalAfterLeavingStaysInTheTray() = runTest(dispatcher) {
        val inbox = Inbox()
        val tray = Tray()
        val model = NotificationViewModel(inbox, tray, NoBots(), Settings())
        model.onResume()
        advanceUntilIdle()
        model.onPause()
        advanceUntilIdle()

        arrive(inbox, tray, "a")
        advanceUntilIdle()

        assertEquals(setOf("a"), tray.entries)
    }

    @Test
    fun typeFilterAppearsOnceANotificationHasAType() = runTest(dispatcher) {
        val inbox = Inbox()
        inbox.insert(item("old"))
        val model = NotificationViewModel(inbox, Tray(), NoBots(), Settings())
        advanceUntilIdle()
        assertFalse(model.state.value.typeFilterAvailable, "only untyped notifications: nothing to filter")

        inbox.insert(item("e", type = "entry_fill"))
        advanceUntilIdle()
        assertTrue(model.state.value.typeFilterAvailable)
        assertEquals(
            setOf(NotificationCategory.Entries, NotificationCategory.Other),
            model.state.value.categories
        )
    }

    @Test
    fun hidingACategoryFiltersTheListAndIsRemembered() = runTest(dispatcher) {
        val inbox = Inbox()
        inbox.insert(item("e", type = "entry"))
        inbox.insert(item("x", type = "exit_fill"))
        inbox.insert(item("n"))
        val settings = Settings()
        val model = NotificationViewModel(inbox, Tray(), NoBots(), settings)
        model.onResume()
        advanceUntilIdle()

        model.setCategoryShown(NotificationCategory.Entries, shown = false)
        advanceUntilIdle()
        assertEquals(listOf("x", "n"), model.state.value.notifications.map { it.ntfyId })

        val reopened = NotificationViewModel(inbox, Tray(), NoBots(), settings)
        reopened.onResume()
        advanceUntilIdle()
        assertEquals(setOf(NotificationCategory.Entries), reopened.state.value.effectiveHidden)
        assertEquals(listOf("x", "n"), reopened.state.value.notifications.map { it.ntfyId })

        reopened.showAllCategories()
        advanceUntilIdle()
        assertEquals(3, reopened.state.value.notifications.size)
    }
}
