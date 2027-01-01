package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.Bot
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** `GET /trades/{id}/custom-data` as FreqTrade answers it (ListCustomData in api_schemas.py). */
class TradeCustomDataTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private var requestedPath: String? = null

    private fun dataSource(status: HttpStatusCode, body: String): TradeRemoteDataSourceImpl {
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/token/login")) {
                respond("""{"access_token":"a","refresh_token":"r"}""", HttpStatusCode.OK, json)
            } else {
                requestedPath = request.url.encodedPath
                respond(body, status, json)
            }
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return TradeRemoteDataSourceImpl(FreqTradeApi(client), SingleBot(bot))
    }

    @Test
    fun readsEveryKindOfValueSortedByKey() = runTest {
        val data = dataSource(
            HttpStatusCode.OK,
            """[{"trade_id":7,"custom_data":[
                {"key":"stage","type":"str","value":"scaling","created_at":"2026-12-04T10:00:00.123456","updated_at":"2026-12-04T12:30:00"},
                {"key":"dca_count","type":"int","value":2,"created_at":"2026-12-04T10:00:00"},
                {"key":"plan","type":"dict","value":{"tp":0.03,"sl":-0.05},"created_at":"2026-12-04T10:00:00"},
                {"key":"armed","type":"bool","value":true,"created_at":"2026-12-04T10:00:00"},
                {"key":"note","type":"NoneType","value":null,"created_at":"2026-12-04T10:00:00"}
            ]}]"""
        ).fetchTradeCustomData(bot.id, 7)

        assertEquals("/api/v1/trades/7/custom-data", requestedPath)
        assertEquals(listOf("armed", "dca_count", "note", "plan", "stage"), data.map { it.key })
        assertEquals(listOf("true", "2", "–", """{"tp":0.03,"sl":-0.05}""", "scaling"), data.map { it.value })
        val stage = data.last()
        assertEquals("2026-12-04T12:30:00", stage.lastWritten)
        assertNull(data.first().updatedAt)
        assertEquals("2026-12-04T10:00:00", data.first().lastWritten)
    }

    @Test
    fun aTradeWithoutDataIsEmpty() = runTest {
        assertEquals(emptyList(), dataSource(HttpStatusCode.OK, "[]").fetchTradeCustomData(bot.id, 7))
    }

    @Test
    fun aBotWithoutTheRouteIsEmpty() = runTest {
        // Before custom data, FastAPI has no such route; a trade the bot doesn't have is also a 404.
        assertEquals(
            emptyList(),
            dataSource(HttpStatusCode.NotFound, """{"detail":"Not Found"}""").fetchTradeCustomData(bot.id, 7)
        )
    }

    @Test
    fun otherErrorsPassThrough() = runTest {
        val e = assertFailsWith<BotApiException> {
            dataSource(HttpStatusCode.BadGateway, """{"error":"Error querying /api/v1/trades/7/custom-data: boom"}""")
                .fetchTradeCustomData(bot.id, 7)
        }
        assertEquals(502, e.statusCode)
    }

    private companion object {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
