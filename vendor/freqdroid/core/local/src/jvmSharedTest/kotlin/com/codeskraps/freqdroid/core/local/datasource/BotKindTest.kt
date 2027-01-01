package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.core.local.secure.FakeSecureStore
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Trading bots and backtest servers on a real SQLite file: migration 14, and who is listed where. */
class BotKindTest {

    private val file = File.createTempFile("freqdroid-kind", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private fun bots() = BotLocalDataSourceImpl(FreqDroidDatabase(driver), BotCredentials(FakeSecureStore()))

    private fun bot(name: String, kind: BotKind) =
        Bot(name = name, apiUrl = "https://$name", username = "u", password = "p", kind = kind)

    @Test
    fun migration14KeepsBotsAsTradingOnes() = runTest {
        driver.execute(
            null,
            """CREATE TABLE botEntity (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, api_url TEXT NOT NULL,
                username TEXT NOT NULL, is_enabled INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0, color TEXT
            )""",
            0
        )
        driver.execute(null, "INSERT INTO botEntity(id, name, api_url, username, color) VALUES (3, 'Old', 'https://a', 'u', '#112233')", 0)
        FreqDroidDatabase.Schema.migrate(driver, 14, FreqDroidDatabase.Schema.version)

        val old = bots().getBots().single()
        assertEquals("Old", old.name)
        assertEquals("#112233", old.color)
        assertEquals(BotKind.TRADING, old.kind)
    }

    @Test
    fun aBacktestServerIsOnlyInTheListOfAll() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val bots = bots()
        bots.insertBot(bot("trades", BotKind.TRADING))
        val server = bots.insertBot(bot("tests", BotKind.BACKTEST))

        assertEquals(listOf("trades"), bots.getBots().map { it.name })
        assertEquals(listOf("trades"), bots.getEnabledBots().map { it.name })
        assertEquals(listOf("trades"), bots.observeBots().first().map { it.name })
        assertEquals(listOf("trades", "tests"), bots.getAllBots().map { it.name })
        assertEquals(listOf("trades", "tests"), bots.observeAllBots().first().map { it.name })
        assertEquals(BotKind.BACKTEST, bots.getBotById(server)?.kind)
        assertTrue(bots.existsByUrl("https://tests"))
    }

    @Test
    fun changingKindForgetsWhatTheServerSent() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val bots = bots()
        val id = bots.insertBot(bot("a", BotKind.TRADING))
        driver.execute(null, "INSERT INTO botStatsCacheEntity(bot_id, kind, payload, fetched_at) VALUES ($id, 'x', '{}', 1)", 0)

        val saved = bots.getBotById(id)!!
        bots.updateBot(saved.copy(name = "b"))
        assertEquals("{}", payload(id))
        bots.updateBot(saved.copy(kind = BotKind.BACKTEST))
        assertEquals(null, payload(id))
    }

    private fun payload(id: Long): String? = driver.executeQuery(
        null,
        "SELECT payload FROM botStatsCacheEntity WHERE bot_id = $id",
        { cursor -> app.cash.sqldelight.db.QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null) },
        0
    ).value
}
