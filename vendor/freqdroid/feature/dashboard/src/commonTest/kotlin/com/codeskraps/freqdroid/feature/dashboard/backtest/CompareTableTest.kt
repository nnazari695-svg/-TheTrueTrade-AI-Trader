package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.ComparedFigures
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.feature.dashboard.bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class CompareTableTest {

    private val good = BotGeneralInfoSnapshot(
        stakeCurrency = "USDT", profitClosedCoin = 120.0, profitClosedRatio = 0.12, winrate = 0.6, profitFactor = 1.371,
        maxDrawdownPct = 8.0, sharpe = 1.5, sortino = -100.0, winningTrades = 30, losingTrades = 20
    )

    private fun figures(info: BotGeneralInfoSnapshot, trades: Int = 50, balance: Double = 1000.0) =
        CompareSource(ComparedFigures(info.toDomain(bot(1)), trades, balance, emptyList(), 3.0, -2.0))

    private fun rows(vararg columns: CompareSource) = compareRows(columns.toList()).associateBy { it.label }
    private fun CompareRow.texts() = values.map { it.text }
    private fun CompareRow.best() = values.map { it.best }

    @Test
    fun theBestOfARowIsMarkedAndLessDrawdownIsBetter() {
        val rows = rows(figures(good), figures(good.copy(profitClosedRatio = -0.05, maxDrawdownPct = 3.0)))
        assertEquals(listOf("+12.00%", "-5.00%"), rows.getValue("Profit").texts())
        assertEquals(listOf(true, false), rows.getValue("Profit").best())
        assertEquals(listOf(false, true), rows.getValue("Max drawdown").best())
        assertEquals(listOf(false, false), rows.getValue("Closed trades").best())
    }

    @Test
    fun valuesThatReadTheSameAreBothOrNeitherTheBest() {
        assertEquals(listOf(false, false), rows(figures(good), figures(good.copy(profitFactor = 1.369))).getValue("Profit factor").best())
        val three = rows(figures(good), figures(good.copy(profitFactor = 1.369)), figures(good.copy(profitFactor = 0.8)))
        assertEquals(listOf(true, true, false), three.getValue("Profit factor").best())
    }

    @Test
    fun whatCantBeSaidIsADashAndNeverTheBest() {
        val rows = rows(figures(good), figures(good.copy(sharpe = -100.0, profitFactor = 0.0)), figures(good.copy(sharpe = 0.5)))
        assertEquals(listOf("1.50", UNKNOWN, "0.50"), rows.getValue("Sharpe").texts())
        assertEquals(listOf(true, false, false), rows.getValue("Sharpe").best())
        assertEquals(UNKNOWN, rows.getValue("Profit factor").texts()[1])
        // Nobody has one: no row.
        assertNull(rows["Sortino"])
        assertNull(rows["Market change"])
    }

    @Test
    fun noTradesIsNoProfitAndNothingElse() {
        val rows = rows(figures(good), figures(BotGeneralInfoSnapshot(), trades = 0))
        assertEquals("0.00%", rows.getValue("Profit").texts()[1].removePrefix("+"))
        assertEquals(UNKNOWN, rows.getValue("Win rate").texts()[1])
        assertEquals("0", rows.getValue("Closed trades").texts()[1])
    }

    @Test
    fun aColumnOnItsWayOrWithoutABalanceHasDashes() {
        val rows = rows(figures(good), CompareSource(null), figures(good, balance = 0.0))
        assertEquals(listOf("+12.00%", UNKNOWN, UNKNOWN), rows.getValue("Profit").texts())
        assertEquals(listOf("60.00%", UNKNOWN, "60.00%"), rows.getValue("Win rate").texts())
    }

    @Test
    fun theMarketIsOnlyABacktests() {
        val run = CompareSource(figures(good).figures, BacktestReport(marketChange = -0.1))
        assertEquals(listOf("-10.00%", UNKNOWN), rows(run, figures(good)).getValue("Market change").texts())
    }

    private fun s(name: String, value: String) = BacktestSetting(name, value)

    @Test
    fun onlySettingsThatDifferAreListed() {
        val one = listOf(s("Timerange", "a"), s("Timeframe", "1h"), s("Fee", "0.1%"), s("Trailing offset", "1%")) to true
        val two = listOf(s("Timerange", "b"), s("Timeframe", "5m"), s("Fee", "0.1%")) to true
        assertEquals(listOf("Timeframe", "Trailing offset"), settingDifferences(listOf(one, two)).map { it.name })
        assertEquals(emptyList(), settingDifferences(listOf(one, one)))
    }

    @Test
    fun whatABotDoesntSayIsntADifference() {
        val run = listOf(s("Timeframe", "1h"), s("Pairs", "20")) to true
        assertEquals(emptyList(), settingDifferences(listOf(run, listOf(s("Timeframe", "1h")) to false)))
        val differ = settingDifferences(listOf(run, listOf(s("Timeframe", "4h")) to false, null to true)).single()
        assertEquals(listOf("1h", "4h", null), differ.values.map { it?.value })
    }

    @Test
    fun aBotsSetupReadsAsABacktests() {
        val info: BotGeneralInfo = BotGeneralInfoSnapshot(
            stakeCurrency = "USDT", stakeAmount = "50", timeframe = "5m", tradingMode = "futures", marginMode = "isolated",
            maxOpenTrades = -1, stoploss = -0.1, roi = listOf(0 to 0.04, 60 to 0.01)
        ).toDomain(bot(1))
        val settings = botSettings(info).associate { it.name to it.value }
        assertEquals("5m", settings["Timeframe"])
        assertEquals("futures isolated", settings["Trading mode"])
        assertEquals("50 USDT", settings["Stake"])
        assertEquals("No limit", settings["Max open trades"])
        assertEquals("-10%", settings["Stoploss"])
        assertEquals("4% from 0 min, 1% from 60 min", settings["ROI"])
        assertNull(settings["Trailing offset"])
    }

    @Test
    fun aBotsStartingBalanceIsWorkedOutWhenItDoesntSay() {
        val info = BotGeneralInfoSnapshot(profitClosedCoin = 50.0, profitClosedRatio = 0.1).toDomain(bot(1))
        assertEquals(800.0, startingBalance(info, BalanceInfo(startingCapital = 800.0)))
        assertEquals(500.0, startingBalance(info, null), 1e-9)
        assertEquals(0.0, startingBalance(BotGeneralInfoSnapshot().toDomain(bot(1)), null))
    }
}
