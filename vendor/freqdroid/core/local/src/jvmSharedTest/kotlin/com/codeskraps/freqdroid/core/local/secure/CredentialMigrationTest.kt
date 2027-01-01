package com.codeskraps.freqdroid.core.local.secure

import app.cash.sqldelight.db.QueryResult
import com.codeskraps.freqdroid.core.local.datasource.NOTIFICATION_ENTITY_V11
import com.codeskraps.freqdroid.core.local.datasource.TRADE_ENTITY_V9
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.datasource.BotLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.SettingsLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Upgrades a version-7 database (plaintext passwords) through migration 7 and
 * [LegacyCredentialMigrator], on a real SQLite file.
 */
class CredentialMigrationTest {

    private val file = File.createTempFile("freqdroid-test", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
    private val store = FakeSecureStore()

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private fun createVersion7WithPlaintext() {
        V7_TABLES.forEach { driver.execute(null, it, 0) }
        driver.execute(
            null,
            """INSERT INTO botEntity(id, name, api_url, username, password, is_enabled, sort_order)
               VALUES (1, 'alpha', 'https://a', 'ft', 'alpha-pw-plaintext', 1, 1),
                      (3, 'beta', 'https://b', 'ft', 'beta-pw-plaintext', 0, 0)""",
            0
        )
        driver.execute(
            null,
            """INSERT INTO botStatsEntity(bot_id, bot_name, api_url, username, password, status, open_count)
               VALUES (1, 'alpha', 'https://a', 'ft', 'alpha-pw-plaintext', 'ONLINE', 2)""",
            0
        )
        driver.execute(
            null,
            """INSERT INTO settingsEntity(key, value)
               VALUES ('ntfy_password', 'ntfy-pw-plaintext'), ('theme_mode', 'DARK')""",
            0
        )
    }

    private fun upgrade(): FreqDroidDatabase {
        FreqDroidDatabase.Schema.migrate(driver, 7, FreqDroidDatabase.Schema.version)
        val db = FreqDroidDatabase(driver)
        LegacyCredentialMigrator(db, driver, store).migrate()
        return db
    }

    @Test
    fun movesEveryPasswordIntoTheSecureStore() = runTest {
        createVersion7WithPlaintext()
        val db = upgrade()

        assertEquals("alpha-pw-plaintext", store.values["bot_password_1"])
        assertEquals("beta-pw-plaintext", store.values["bot_password_3"])
        assertEquals("ntfy-pw-plaintext", store.values["ntfy_password"])

        val bots = BotLocalDataSourceImpl(db, BotCredentials(store)).getBots()
        assertEquals(listOf("beta", "alpha"), bots.map { it.name })
        assertEquals(listOf("beta-pw-plaintext", "alpha-pw-plaintext"), bots.map { it.password })
        assertFalse(bots.any { it.needsCredentials })
        assertEquals(listOf(false, true), bots.map { it.isEnabled })

        // The old stats table, with its copy of the password, is gone (migration 13).
        assertEquals(emptyList(), columns("botStatsEntity"))

        val settings = SettingsLocalDataSourceImpl(db, store)
        assertEquals("ntfy-pw-plaintext", settings.getSecret("ntfy_password"))
        assertEquals("DARK", settings.getString("theme_mode", ""))
    }

    @Test
    fun noPlaintextIsLeftInTheDatabaseFile() {
        createVersion7WithPlaintext()
        upgrade()

        assertFalse(columns("botEntity").contains("password"))
        assertFalse(columns("botStatsEntity").contains("password"))
        assertEquals(listOf("theme_mode"), settingsKeys())

        driver.close()
        val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
        listOf("alpha-pw-plaintext", "beta-pw-plaintext", "ntfy-pw-plaintext").forEach {
            assertFalse(it in bytes, "$it still in the database file")
        }
    }

    @Test
    fun aFailedWriteKeepsThePlaintextRowForTheNextLaunch() {
        createVersion7WithPlaintext()
        store.failingWrites += "bot_password_3"
        upgrade()

        assertEquals(listOf("legacy_bot_password_3", "theme_mode"), settingsKeys())
        assertEquals("alpha-pw-plaintext", store.values["bot_password_1"])

        // Next launch, the Keystore works again.
        store.failingWrites.clear()
        val moved = LegacyCredentialMigrator(FreqDroidDatabase(driver), driver, store).migrate()

        assertEquals(1, moved)
        assertEquals("beta-pw-plaintext", store.values["bot_password_3"])
        assertEquals(listOf("theme_mode"), settingsKeys())
    }

    @Test
    fun runsOnlyOnce() {
        createVersion7WithPlaintext()
        upgrade()

        assertEquals(0, LegacyCredentialMigrator(FreqDroidDatabase(driver), driver, store).migrate())
    }

    @Test
    fun freshInstallHasNothingToMigrate() {
        FreqDroidDatabase.Schema.create(driver)
        val db = FreqDroidDatabase(driver)

        assertEquals(0, LegacyCredentialMigrator(db, driver, store).migrate())
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun undecryptablePasswordsMarkBotsAsNeedingCredentials() = runTest {
        createVersion7WithPlaintext()
        val db = upgrade()
        // e.g. the Keystore key didn't survive a restore
        store.unreadable += "bot_password_1"
        val bots = BotLocalDataSourceImpl(db, BotCredentials(store))

        val alpha = bots.getBotById(1)!!
        assertTrue(alpha.needsCredentials)
        assertEquals("", alpha.password)
        assertFalse(bots.getBotById(3)!!.needsCredentials)
        assertTrue(bots.observeBots().first().single { it.id == 1L }.needsCredentials)

        // Re-entering the password in the bot editor fixes it.
        bots.updateBot(alpha.copy(password = "typed-again"))
        val fixed = bots.getBotById(1)!!
        assertFalse(fixed.needsCredentials)
        assertEquals("typed-again", fixed.password)
    }

    @Test
    fun botCrudKeepsPasswordsOutOfSqlite() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val db = FreqDroidDatabase(driver)
        val bots = BotLocalDataSourceImpl(db, BotCredentials(store))

        val id = bots.insertBot(Bot(name = "n", apiUrl = "https://n", username = "u", password = "pw-1"))
        assertEquals("pw-1", store.values[BotCredentials.passwordKey(id)])
        assertEquals("pw-1", bots.observeBots().first().single().password)

        bots.updateBot(bots.getBotById(id)!!.copy(password = "pw-2"))
        assertEquals("pw-2", bots.getBotById(id)!!.password)

        bots.deleteBot(id)
        assertNull(store.values[BotCredentials.passwordKey(id)])
    }

    @Test
    fun aFailedSecretWriteRollsBackTheInsert() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val db = FreqDroidDatabase(driver)
        val bots = BotLocalDataSourceImpl(db, BotCredentials(store))
        store.failingWrites += BotCredentials.passwordKey(1)

        runCatching {
            bots.insertBot(Bot(name = "n", apiUrl = "https://n", username = "u", password = "pw"))
        }

        assertFalse(bots.hasBots())
    }

    private fun columns(table: String): List<String> =
        driver.executeQuery(null, "PRAGMA table_info($table)", { cursor ->
            val names = mutableListOf<String>()
            while (cursor.next().value) names += cursor.getString(1)!!
            QueryResult.Value(names)
        }, 0).value

    private fun settingsKeys(): List<String> =
        driver.executeQuery(null, "SELECT key FROM settingsEntity ORDER BY key", { cursor ->
            val keys = mutableListOf<String>()
            while (cursor.next().value) keys += cursor.getString(0)!!
            QueryResult.Value(keys)
        }, 0).value

    private companion object {
        // The tables migrations 7 and 8 touch, as version 7 created them.
        val V7_TABLES = listOf(
            // Migration 10 adds fee columns to it.
            TRADE_ENTITY_V9,
            // Migration 11 adds a type column to it.
            NOTIFICATION_ENTITY_V11,
            // Rebuilt by migration 8.
            """CREATE TABLE plotConfigEntity (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                main_plot TEXT NOT NULL DEFAULT '{}',
                subplots TEXT NOT NULL DEFAULT '{}'
            )""",
            """CREATE TABLE botEntity (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                api_url TEXT NOT NULL,
                username TEXT NOT NULL,
                password TEXT NOT NULL,
                is_enabled INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0
            )""",
            """CREATE TABLE botStatsEntity (
                bot_id INTEGER NOT NULL PRIMARY KEY,
                bot_name TEXT NOT NULL,
                api_url TEXT NOT NULL,
                username TEXT NOT NULL,
                password TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'OFFLINE',
                is_live INTEGER NOT NULL DEFAULT 0,
                open_count INTEGER NOT NULL DEFAULT 0,
                max_count INTEGER NOT NULL DEFAULT 0,
                total_trades INTEGER NOT NULL DEFAULT 0,
                open_profit_ratio REAL NOT NULL DEFAULT 0.0,
                open_profit_abs REAL NOT NULL DEFAULT 0.0,
                closed_profit_ratio REAL NOT NULL DEFAULT 0.0,
                closed_profit_abs REAL NOT NULL DEFAULT 0.0,
                balance REAL NOT NULL DEFAULT 0.0,
                stake_currency TEXT NOT NULL DEFAULT '',
                winning_trades INTEGER NOT NULL DEFAULT 0,
                losing_trades INTEGER NOT NULL DEFAULT 0
            )""",
            """CREATE TABLE settingsEntity (
                key TEXT NOT NULL PRIMARY KEY,
                value TEXT NOT NULL
            )""",
        )
    }
}
