package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What FreqTrade 2026.9 answers to DELETE /trades/{id}/open-order (seen against a dry-run bot). */
class CancelOpenOrderTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")

    private fun dataSource(status: HttpStatusCode, body: String): TradeActionDataSourceImpl {
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/token/login")) {
                respond("""{"access_token":"a","refresh_token":"r"}""", HttpStatusCode.OK, json)
            } else {
                respond(body, status, json)
            }
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return TradeActionDataSourceImpl(FreqTradeApi(client), SingleBot(bot))
    }

    @Test
    fun cancelledUnfilledEntryIsReportedAsSuccess() = runTest {
        // The bot cancels the order, deletes the now-empty trade, then fails to echo it back.
        val result = dataSource(
            HttpStatusCode.BadGateway,
            """{"error":"Error querying /api/v1/trades/1/open-order: no active trade"}""",
        ).cancelOpenOrder(bot.id, 1)

        assertTrue("removed trade #1" in result, result)
    }

    @Test
    fun otherRefusalsStillFail() = runTest {
        val e = assertFailsWith<BotApiException> {
            dataSource(
                HttpStatusCode.BadGateway,
                """{"error":"Error querying /api/v1/trades/1/open-order: No open order for trade_id."}""",
            ).cancelOpenOrder(bot.id, 1)
        }
        assertEquals("No open order for trade_id.", e.message)
    }

    @Test
    fun normalCancelIsSuccess() = runTest {
        val result = dataSource(HttpStatusCode.OK, """{"trade_id":1,"pair":"BTC/USDT"}""").cancelOpenOrder(bot.id, 1)
        assertEquals("Open order cancelled for trade #1", result)
    }

    private companion object {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
    }
}

internal class SingleBot(private val bot: Bot) : BotLocalDataSource {
    override fun observeBots(): Flow<List<Bot>> = flowOf(listOf(bot))
    override suspend fun getBots(): List<Bot> = listOf(bot)
    override suspend fun getEnabledBots(): List<Bot> = listOf(bot)
    override suspend fun getBotById(id: Long): Bot? = bot.takeIf { it.id == id }
    override suspend fun existsByUrl(apiUrl: String): Boolean = false
    override suspend fun insertBot(bot: Bot): Long = error("unused")
    override suspend fun setEnabled(id: Long, enabled: Boolean) {}
    override suspend fun deleteBot(id: Long) {}
    override suspend fun hasBots(): Boolean = true
    override suspend fun updateBotOrder(orderedIds: List<Long>) {}
    override suspend fun updateBotName(id: Long, name: String) {}
    override suspend fun updateBot(bot: Bot) {}
}
