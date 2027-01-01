package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BacktestResultsTest {

    private val server = Bot(id = 4, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)
    private var saved: Bot? = server
    private val asked = mutableListOf<String>()
    private val stored = mutableMapOf<String, String>()

    private val bots = object : BotLocalDataSource {
        override fun observeBots(): Flow<List<Bot>> = flowOf(emptyList())
        override suspend fun getBots() = emptyList<Bot>()
        override suspend fun getEnabledBots() = emptyList<Bot>()
        override suspend fun getBotById(id: Long) = saved?.takeIf { it.id == id }
        override suspend fun existsByUrl(apiUrl: String) = false
        override suspend fun insertBot(bot: Bot) = 0L
        override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
        override suspend fun deleteBot(id: Long) = Unit
        override suspend fun hasBots() = true
        override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
        override suspend fun updateBotName(id: Long, name: String) = Unit
        override suspend fun updateBot(bot: Bot) = Unit
    }
    private val settings = object : SettingsLocalDataSource {
        override fun getString(key: String, default: String) = stored[key] ?: default
        override fun putString(key: String, value: String) { stored[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }
    private val remote = object : BacktestDataSource {
        override suspend fun runs(server: Bot) = emptyList<BacktestRun>()
        override suspend fun result(server: Bot, filename: String, strategy: String): BacktestResult {
            asked += filename
            delay(10)
            return BacktestResult(
                filename, strategy, BotGeneralInfoSnapshot(profitClosedRatio = 0.25), emptyList(), emptyList(), BalanceInfo(),
                WalletHistory(emptyList(), null, "USDT"), BacktestReport(), emptyList(), 0, 1
            )
        }

        override suspend fun equity(server: Bot, filename: String, strategy: String, stakeCurrency: String): WalletHistory? {
            asked += "equity $filename $stakeCurrency"
            return WalletHistory(listOf(WalletPoint(1, 2.0)), null, stakeCurrency).takeIf { filename != "old" }
        }

        override suspend fun market(server: Bot, filename: String): List<WalletPoint>? {
            asked += "market $filename"
            return listOf(WalletPoint(1, 1.0)).takeIf { filename != "old" }
        }

        override suspend fun setNotes(server: Bot, filename: String, strategy: String, notes: String) = Unit
        override suspend fun delete(server: Bot, filename: String) = Unit
    }

    private fun results() = BacktestResults(bots, remote, settings)
    private fun key(file: String) = BacktestKey(4, file, "S")

    @Test
    fun aResultIsFetchedOnceForEveryScreenOfIt() = runTest {
        val results = results()
        listOf(async { results.result(key("a")) }, async { results.result(key("a")) }).awaitAll()
        results.equity(key("a"))
        results.equity(key("a"))
        assertEquals(listOf("a", "equity a USDT"), asked)
    }

    @Test
    fun onlyTheLastTwoAreKept() = runTest {
        val results = results()
        listOf("a", "b", "a", "c", "a", "b").forEach { results.result(key(it)) }
        assertEquals(listOf("a", "b", "c", "b"), asked)
    }

    @Test
    fun theMarketIsAskedForOnce() = runTest {
        val results = results()
        repeat(2) { assertEquals(1, results.market(key("a"))?.size) }
        repeat(2) { assertNull(results.market(key("old"))) }
        assertEquals(listOf("market a", "market old"), asked.filter { it.startsWith("market") })
    }

    @Test
    fun anOlderServersMissingWalletIsAskedForOnce() = runTest {
        val results = results()
        assertNull(results.equity(key("old")))
        assertNull(results.equity(key("old")))
        assertEquals(1, asked.count { it.startsWith("equity") })
    }

    @Test
    fun anotherAddressIsAnotherServer() = runTest {
        val results = results()
        results.result(key("a"))
        saved = server.copy(name = "renamed")
        results.result(key("a"))
        assertEquals(1, asked.size)
        saved = server.copy(apiUrl = "http://other")
        results.result(key("a"))
        assertEquals(2, asked.size)
        saved = null
        assertFailsWith<BacktestServerGoneException> { results.result(key("a")) }
    }

    @Test
    fun whatARunMadeIsRememberedAfterARestart() = runTest {
        results().result(key("a"))
        val later = results()
        later.loadProfits(4)
        assertEquals(mapOf(BacktestResults.profitKey("a", "S") to 0.25), later.profits.value[4])
    }
}
