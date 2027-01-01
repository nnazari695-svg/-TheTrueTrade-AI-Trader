package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** tradeEntity as versions up to 10 created it, before trades kept their fees. */
internal const val TRADE_ENTITY_V9 = """CREATE TABLE tradeEntity (
                bot_id INTEGER NOT NULL,
                trade_id INTEGER NOT NULL,
                pair TEXT NOT NULL,
                stake_amount REAL NOT NULL,
                amount REAL NOT NULL,
                open_date TEXT NOT NULL,
                close_date TEXT,
                open_rate REAL NOT NULL,
                close_rate REAL,
                profit_abs REAL NOT NULL DEFAULT 0.0,
                profit_ratio REAL NOT NULL DEFAULT 0.0,
                is_open INTEGER NOT NULL DEFAULT 0,
                leverage REAL,
                is_short INTEGER NOT NULL DEFAULT 0,
                enter_tag TEXT,
                exit_reason TEXT,
                PRIMARY KEY (bot_id, trade_id)
            )"""

/**
 * Migrations 10 and 12 on a real SQLite file: fee columns, then the price range, each dropping
 * the closed trades for a refetch.
 */
class TradeFeeMigrationTest {

    private val file = File.createTempFile("freqdroid-trades", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    @Test
    fun migration10DropsClosedTradesAndKeepsOpenOnesWithoutFees() {
        driver.execute(null, TRADE_ENTITY_V9, 0)
        driver.execute(
            null,
            """INSERT INTO tradeEntity(bot_id, trade_id, pair, stake_amount, amount, open_date, open_rate, is_open)
               VALUES (1, 1, 'BTC/USDT', 10.0, 1.0, '2026-01-01', 1.0, 0),
                      (1, 2, 'ETH/USDT', 10.0, 1.0, '2026-01-02', 1.0, 1)""",
            0
        )

        FreqDroidDatabase.Schema.migrate(driver, 10, 11)
        // And 12 (11 is the notifications table, not here): the queries read its columns.
        FreqDroidDatabase.Schema.migrate(driver, 12, 13)
        val queries = FreqDroidDatabase(driver).tradeQueries

        val open = queries.selectByBotAndPair(1, "ETH/USDT").executeAsList()
        assertEquals(listOf(2L), open.map { it.trade_id })
        assertNull(open.single().fee_open_cost)
        assertEquals(emptyList(), queries.selectByBotAndPair(1, "BTC/USDT").executeAsList())
    }

    @Test
    fun migration12DropsClosedTradesAgainAndKeepsOpenOnesWithoutRates() {
        driver.execute(null, TRADE_ENTITY_V9, 0)
        FreqDroidDatabase.Schema.migrate(driver, 10, 11)
        driver.execute(
            null,
            """INSERT INTO tradeEntity(bot_id, trade_id, pair, stake_amount, amount, open_date, open_rate, is_open, fee_open_cost)
               VALUES (1, 1, 'BTC/USDT', 10.0, 1.0, '2026-01-01', 1.0, 0, 0.01),
                      (1, 2, 'ETH/USDT', 10.0, 1.0, '2026-01-02', 1.0, 1, 0.01)""",
            0
        )

        FreqDroidDatabase.Schema.migrate(driver, 12, 13)
        val queries = FreqDroidDatabase(driver).tradeQueries

        val open = queries.selectByBotAndPair(1, "ETH/USDT").executeAsList().single()
        assertEquals(0.01, open.fee_open_cost)
        assertNull(open.max_rate)
        assertNull(open.min_rate)
        assertEquals(emptyList(), queries.selectByBotAndPair(1, "BTC/USDT").executeAsList())
    }
}
