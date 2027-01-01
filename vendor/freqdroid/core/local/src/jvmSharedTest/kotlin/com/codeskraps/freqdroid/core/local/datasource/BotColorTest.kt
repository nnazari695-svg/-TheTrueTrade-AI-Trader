package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.core.local.secure.FakeSecureStore
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A bot's colour on a real SQLite file: migration 9, insert and update. */
class BotColorTest {

    private val file = File.createTempFile("freqdroid-bot", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    @Test
    fun migration9KeepsBotsWithoutAColour() = runTest {
        driver.execute(
            null,
            """CREATE TABLE botEntity (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                api_url TEXT NOT NULL,
                username TEXT NOT NULL,
                is_enabled INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0
            )""",
            0
        )
        driver.execute(null, "INSERT INTO botEntity(id, name, api_url, username) VALUES (3, 'Old', 'https://a', 'u')", 0)

        // Migration 10 adds fee columns to it.
        driver.execute(null, TRADE_ENTITY_V9, 0)
        // Migration 11 adds a type column to it.
        driver.execute(null, NOTIFICATION_ENTITY_V11, 0)

        FreqDroidDatabase.Schema.migrate(driver, 9, FreqDroidDatabase.Schema.version)
        val bots = BotLocalDataSourceImpl(FreqDroidDatabase(driver), BotCredentials(FakeSecureStore()))

        val old = bots.getBotById(3)
        assertEquals("Old", old?.name)
        assertNull(old?.color)
    }

    @Test
    fun colourIsSavedAndChanged() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val bots = BotLocalDataSourceImpl(FreqDroidDatabase(driver), BotCredentials(FakeSecureStore()))

        val id = bots.insertBot(Bot(name = "A", apiUrl = "https://a", username = "u", password = "p", color = "#E91E63"))
        assertEquals("#E91E63", bots.getBotById(id)?.color)

        bots.updateBot(bots.getBotById(id)!!.copy(color = null))
        assertNull(bots.getBotById(id)?.color)

        bots.updateBot(bots.getBotById(id)!!.copy(color = "#4CAF50"))
        assertEquals("#4CAF50", bots.getBotById(id)?.color)
    }
}
