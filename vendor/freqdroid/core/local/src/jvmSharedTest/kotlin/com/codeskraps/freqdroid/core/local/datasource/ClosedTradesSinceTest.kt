package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.model.Trade
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** `selectClosedSince` on a real SQLite file. */
class ClosedTradesSinceTest {

    private val file = File.createTempFile("freqdroid-closed-since", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private fun trade(botId: Long, id: Int, close: String?) = Trade(
        botId = botId, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = "2026-11-01 00:00:00", closeDate = close, openRate = 1.0, closeRate = null, profitAbs = 0.0,
        profitRatio = 0.0, isOpen = close == null, leverage = null, isShort = false, enterTag = null, exitReason = null
    )

    @Test
    fun startsAtMidnightOfTheDayAndLeavesOutOpenTradesAndBotsTurnedOff() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        listOf(1L to 1, 2L to 0).forEach { (id, enabled) ->
            driver.execute(
                null,
                "INSERT INTO botEntity (id, name, api_url, username, is_enabled) VALUES ($id, 'b$id', '', '', $enabled)",
                0
            )
        }
        val local = TradeLocalDataSourceImpl(FreqDroidDatabase(driver))
        local.saveTrades(
            listOf(
                trade(1, 1, "2026-11-15 23:59:59"),
                trade(1, 2, "2026-11-16 00:00:00"),
                trade(1, 3, "2026-12-15 10:00:00"),
                trade(1, 4, null),
                trade(2, 5, "2026-12-15 10:00:00"),
            )
        )
        assertEquals(listOf(3, 2), local.observeClosedTradesSince("2026-11-16").first().map { it.tradeId })
    }
}
