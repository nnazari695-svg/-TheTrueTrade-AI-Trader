package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotSysInfo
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

/** `GET /sysinfo` as FreqTrade answers it (SysInfo in api_schemas.py), old and new. */
class SysInfoTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")

    private fun dataSource(status: HttpStatusCode, body: String): BotStatsRemoteDataSourceImpl {
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/token/login")) {
                respond("""{"access_token":"a","refresh_token":"r"}""", HttpStatusCode.OK, json)
            } else {
                assertEquals("/api/v1/sysinfo", request.url.encodedPath)
                respond(body, status, json)
            }
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return BotStatsRemoteDataSourceImpl(FreqTradeApi(client))
    }

    @Test
    fun readsTheCurrentShape() = runTest {
        val sys = dataSource(
            HttpStatusCode.OK,
            """{"cpu_pct":[10.0,30.0],"cpu_load":[{"cpu":0,"pct":10.0},{"cpu":1,"pct":30.0}],
               "cpu_avg":20.0,"cpu_load_avg":{"1m":0.42,"5m":0.38,"15m":0.3},"cpu_count":2,"ram_pct":63.4}"""
        ).fetchSysInfo(bot)
        assertEquals(BotSysInfo(cpuPct = 20.0, cpuCount = 2, load1m = 0.42, load5m = 0.38, load15m = 0.3, ramPct = 63.4), sys)
    }

    @Test
    fun anOlderBotSendsPerCorePercentagesOnly() = runTest {
        val sys = dataSource(HttpStatusCode.OK, """{"cpu_pct":[10.0,20.0,30.0],"ram_pct":50.0}""").fetchSysInfo(bot)
        assertEquals(BotSysInfo(cpuPct = 20.0, cpuCount = 3, ramPct = 50.0), sys)
    }

    @Test
    fun aBotWithoutTheRouteHasNone() = runTest {
        assertNull(dataSource(HttpStatusCode.NotFound, """{"detail":"Not Found"}""").fetchSysInfo(bot))
    }

    @Test
    fun otherErrorsPassThrough() = runTest {
        val e = assertFailsWith<BotApiException> {
            dataSource(HttpStatusCode.InternalServerError, """{"detail":"psutil failed"}""").fetchSysInfo(bot)
        }
        assertEquals(500, e.statusCode)
    }

    private companion object {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
