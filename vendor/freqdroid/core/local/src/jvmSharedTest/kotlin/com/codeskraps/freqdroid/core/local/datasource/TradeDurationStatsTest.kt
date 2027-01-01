package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeOutcome
import com.codeskraps.freqdroid.domain.model.durationStatsOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** `selectDurationStats` on a real SQLite file agrees with the domain's `durationStatsOf`. */
class TradeDurationStatsTest {

    private val file = File.createTempFile("freqdroid-durations", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private fun trade(id: Int, open: String, close: String?, profit: Double, isShort: Boolean = false) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = open, closeDate = close, openRate = 1.0, closeRate = null, profitAbs = 0.0,
        profitRatio = profit, isOpen = close == null, leverage = null, isShort = isShort, enterTag = null,
        exitReason = null
    )

    @Test
    fun sqlMatchesTheDomain() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val trades = listOf(
            trade(1, "2026-12-04 10:00:00", "2026-12-04 11:00:00", 0.02),
            trade(2, "2026-12-04 10:00:00", "2026-12-04 13:00:00", 0.01),
            trade(3, "2026-12-03 10:00:00", "2026-12-04 10:00:00", -0.03),
            trade(4, "2026-12-04 10:00:00", "2026-12-04 10:30:00", 0.0),
            trade(5, "2026-12-04 10:00:00", "2026-12-04 10:10:00", -0.01, isShort = true),
            trade(6, "2026-12-04 10:00:00", null, 0.05)
        )
        val local = TradeLocalDataSourceImpl(FreqDroidDatabase(driver))
        local.saveTrades(trades)

        fun List<com.codeskraps.freqdroid.domain.model.TradeDurationStat>.keyed() =
            associate { Pair(it.isShort, it.outcome) to (it.count to it.totalSeconds) }

        val fromSql = local.observeDurationStats().first().keyed()
        assertEquals(durationStatsOf(trades).keyed(), fromSql)
        assertEquals(2 to 4 * 3600.0, fromSql[Pair(false, TradeOutcome.WIN)])
    }
}
