package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** `POST /locks` as FreqTrade answers it (LocksPayload / Locks in api_schemas.py). */
class AddPairLockTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")
    private var sentBody: String? = null

    private fun dataSource(status: HttpStatusCode, body: String): BotStatsRemoteDataSourceImpl {
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/token/login")) {
                respond("""{"access_token":"a","refresh_token":"r"}""", HttpStatusCode.OK, json)
            } else {
                assertEquals(HttpMethod.Post, request.method)
                assertEquals("/api/v1/locks", request.url.encodedPath)
                sentBody = (request.body as TextContent).text
                respond(body, status, json)
            }
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return BotStatsRemoteDataSourceImpl(FreqTradeApi(client))
    }

    @Test
    fun sendsOneLockWithAnIsoUntilAndReturnsTheLocks() = runTest {
        val locks = dataSource(
            HttpStatusCode.OK,
            """{"lock_count":1,"locks":[{"id":7,"pair":"ETH/USDT","lock_time":"2026-12-04 12:00:00",
               "lock_timestamp":1796385600000,"lock_end_time":"2026-12-04 13:00:00",
               "lock_end_timestamp":1796389200000,"reason":"news","side":"long","active":true}]}"""
        ).addPairLock(bot, "ETH/USDT", "long", untilMs = 1_796_389_200_000, reason = " news ")

        assertEquals(listOf(7), locks.map { it.id })
        val sent = Json.parseToJsonElement(sentBody!!).jsonArray.single().jsonObject
        assertEquals("ETH/USDT", sent["pair"]!!.jsonPrimitive.content)
        assertEquals("long", sent["side"]!!.jsonPrimitive.content)
        assertEquals("2026-12-04T13:00:00Z", sent["until"]!!.jsonPrimitive.content)
        assertEquals("news", sent["reason"]!!.jsonPrimitive.content)
    }

    @Test
    fun blankReasonIsLeftOut() = runTest {
        dataSource(HttpStatusCode.OK, """{"lock_count":0,"locks":[]}""")
            .addPairLock(bot, "ETH/USDT", "*", untilMs = 1_796_389_200_000, reason = "  ")
        val sent = Json.parseToJsonElement(sentBody!!).jsonArray.single().jsonObject
        assertNull(sent["reason"]?.jsonPrimitive?.content)
    }

    @Test
    fun aBotWithoutTheRouteSaysWhichFreqTradeItNeeds() = runTest {
        // Before 2024.4 only GET /locks exists, so FastAPI answers 405.
        val e = assertFailsWith<UnsupportedApiFeatureException> {
            dataSource(HttpStatusCode.MethodNotAllowed, """{"detail":"Method Not Allowed"}""")
                .addPairLock(bot, "ETH/USDT", "*", untilMs = 1_796_389_200_000, reason = "")
        }
        assertEquals(ApiFeature.ADD_PAIR_LOCK, e.feature)
        assertEquals("Requires FreqTrade 2024.4+", e.message)
    }

    @Test
    fun otherRefusalsPassThrough() = runTest {
        val e = assertFailsWith<BotApiException> {
            dataSource(HttpStatusCode.UnprocessableEntity, """{"detail":"Input should be a valid datetime"}""")
                .addPairLock(bot, "ETH/USDT", "*", untilMs = 1_796_389_200_000, reason = "")
        }
        assertEquals(422, e.statusCode)
    }

    private companion object {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
