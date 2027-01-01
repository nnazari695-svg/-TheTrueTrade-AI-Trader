package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** notificationEntity as versions 3 to 11 created it; migration 11 adds its type column. */
internal const val NOTIFICATION_ENTITY_V11 = """CREATE TABLE notificationEntity (
    id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, ntfy_id TEXT NOT NULL, bot_name TEXT NOT NULL,
    title TEXT NOT NULL, message TEXT NOT NULL, topic TEXT NOT NULL,
    priority INTEGER NOT NULL DEFAULT 3, received_at INTEGER NOT NULL, is_read INTEGER NOT NULL DEFAULT 0
)"""

/** The notification list's bot and type filters, and migration 11, on a real SQLite file. */
class NotificationTypeFilterTest {

    private val file = File.createTempFile("freqdroid-notif", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private fun item(id: String, bot: String, type: String?, at: Long) = NotificationItem(
        ntfyId = id, botName = bot, title = bot, message = "m $id", topic = "fcm", receivedAt = at, type = type
    )

    @Test
    fun filtersByBotAndCategory() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val source = NotificationLocalDataSourceImpl(FreqDroidDatabase(driver))
        source.insert(item("1", "A", "entry", 1))
        source.insert(item("2", "A", "exit_fill", 2))
        source.insert(item("3", "B", null, 3))
        source.insert(item("4", "B", "new_candle", 4))
        source.insert(item("5", "B", "strategy_msg", 5))

        fun ids(list: List<NotificationItem>) = list.map { it.ntfyId }
        assertEquals(listOf("5", "4", "3", "2", "1"), ids(source.getPaged(10, 0)))
        assertEquals(listOf("5", "4", "3"), ids(source.getPaged(10, 0, botName = "B")))
        assertEquals(
            listOf("5", "2"),
            ids(source.getPaged(10, 0, hidden = setOf(NotificationCategory.Entries, NotificationCategory.Other)))
        )
        assertEquals(listOf("4", "3"), ids(source.getPaged(10, 0, botName = "B", hidden = setOf(NotificationCategory.Strategy))))
        assertEquals(emptyList(), source.getPaged(10, 0, hidden = NotificationCategory.entries.toSet()))
        assertEquals(
            setOf(NotificationCategory.Entries, NotificationCategory.Exits, NotificationCategory.Strategy, NotificationCategory.Other),
            source.observeCategories().first()
        )
    }

    @Test
    fun migration11TypesOldLiquidationWarnings() {
        driver.execute(null, NOTIFICATION_ENTITY_V11, 0)
        driver.execute(null, "INSERT INTO notificationEntity(ntfy_id, bot_name, title, message, topic, received_at) VALUES ('a','B','B','⚠️ *Liquidation warning* (#4)','t',1), ('b','B','B','Trade opened (#5)','t',2)", 0)
        FreqDroidDatabase.Schema.migrate(driver, 11, 12)

        val db = FreqDroidDatabase(driver)
        val types = db.notificationQueries.selectTypes().executeAsList().map { it.type }.toSet()
        assertEquals(setOf("liquidation_warning", null), types)
    }
}
