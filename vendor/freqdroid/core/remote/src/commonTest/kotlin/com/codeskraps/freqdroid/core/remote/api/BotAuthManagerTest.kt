package com.codeskraps.freqdroid.core.remote.api

import com.codeskraps.freqdroid.domain.model.BotAuthException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BotAuthManagerTest {

    private val url = "http://bot.test:8080"
    private val user = "freqtrader"
    private val pass = "s3cret"
    private val basic = "Basic " + Base64.encode("$user:$pass".encodeToByteArray())

    /** Minimal FreqTrade auth model: Basic or a currently valid access token opens `/count`. */
    private class FakeBot(
        val expectedBasic: String,
        /** Status for `/token/login` when the bot is too old to have it; null = normal behaviour. */
        val loginStatus: HttpStatusCode? = null,
        val loginDelayMs: Long = 0,
    ) {
        val lock = Mutex()
        var loginCalls = 0
        var refreshCalls = 0
        var issued = 0
        val validAccess = mutableSetOf<String>()
        val validRefresh = mutableSetOf<String>()
        val dataAuthHeaders = mutableListOf<String?>()

        suspend fun handle(scope: MockRequestHandleScope, request: HttpRequestData): HttpResponseData {
            val path = request.url.encodedPath
            val auth = request.headers[HttpHeaders.Authorization]
            return when (path) {
                "/api/v1/token/login" -> {
                    lock.withLock { loginCalls++ }
                    delay(loginDelayMs)
                    when {
                        loginStatus != null -> scope.respond("""{"detail":"Not Found"}""", loginStatus)
                        auth != expectedBasic -> scope.respond("""{"detail":"Incorrect username or password"}""", HttpStatusCode.Unauthorized)
                        else -> lock.withLock {
                            issued++
                            val access = "access-$issued"
                            val refresh = "refresh-$issued"
                            validAccess += access
                            validRefresh += refresh
                            scope.json("""{"access_token":"$access","refresh_token":"$refresh"}""")
                        }
                    }
                }
                "/api/v1/token/refresh" -> lock.withLock {
                    refreshCalls++
                    val token = auth?.removePrefix("Bearer ")
                    if (token != null && token in validRefresh) {
                        issued++
                        val access = "access-$issued"
                        validAccess += access
                        scope.json("""{"access_token":"$access"}""")
                    } else {
                        scope.respond("""{"detail":"Could not validate credentials"}""", HttpStatusCode.Unauthorized)
                    }
                }
                else -> lock.withLock {
                    dataAuthHeaders += auth
                    val ok = auth == expectedBasic ||
                        (auth?.startsWith("Bearer ") == true && auth.removePrefix("Bearer ") in validAccess)
                    if (ok) scope.json("""{"current":1,"max":3,"total_stake":10.0}""")
                    else scope.respond("""{"detail":"Unauthorized"}""", HttpStatusCode.Unauthorized)
                }
            }
        }

        private fun MockRequestHandleScope.json(body: String) =
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    private fun apiFor(bot: FakeBot): FreqTradeApi {
        val client = HttpClient(MockEngine { request -> bot.handle(this, request) }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return FreqTradeApi(client)
    }

    @Test
    fun logsInOnceAndSendsBearer() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)

        repeat(3) { assertEquals(1, api.getCount(url, user, pass).current) }

        assertEquals(1, bot.loginCalls)
        assertEquals<List<String?>>(listOf("Bearer access-1", "Bearer access-1", "Bearer access-1"), bot.dataAuthHeaders)
    }

    @Test
    fun expiredAccessTokenRefreshesAndRetriesOnce() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)
        api.getCount(url, user, pass)

        bot.validAccess.clear() // access token expired
        assertEquals(1, api.getCount(url, user, pass).current)

        assertEquals(1, bot.loginCalls)
        assertEquals(1, bot.refreshCalls)
        assertEquals<List<String?>>(listOf("Bearer access-1", "Bearer access-1", "Bearer access-2"), bot.dataAuthHeaders)
    }

    @Test
    fun rejectedRefreshTokenFallsBackToLogin() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)
        api.getCount(url, user, pass)

        // e.g. the bot restarted with a new jwt_secret_key
        bot.validAccess.clear()
        bot.validRefresh.clear()
        assertEquals(1, api.getCount(url, user, pass).current)

        assertEquals(2, bot.loginCalls)
        assertEquals(1, bot.refreshCalls)
        assertEquals("Bearer access-2", bot.dataAuthHeaders.last())
    }

    @Test
    fun wrongPasswordThrowsBotAuthExceptionWithoutRetryingForever() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)

        assertFailsWith<BotAuthException> { api.getCount(url, user, "wrong") }
        assertEquals(1, bot.loginCalls)
        assertTrue(bot.dataAuthHeaders.isEmpty(), "no data request should be sent without a session")
    }

    @Test
    fun concurrentRequestsShareOneLogin() = runTest {
        val bot = FakeBot(basic, loginDelayMs = 50)
        val api = apiFor(bot)

        (1..20).map { async { api.getCount(url, user, pass) } }.awaitAll()

        assertEquals(1, bot.loginCalls)
        assertEquals(20, bot.dataAuthHeaders.count { it == "Bearer access-1" })
    }

    @Test
    fun concurrent401sShareOneRefresh() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)
        api.getCount(url, user, pass)
        bot.validAccess.clear()

        (1..10).map { async { api.getCount(url, user, pass) } }.awaitAll()

        assertEquals(1, bot.loginCalls)
        assertEquals(1, bot.refreshCalls)
    }

    @Test
    fun fallsBackToBasicWhenLoginEndpointIsMissing() = runTest {
        for (status in listOf(HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed)) {
            val bot = FakeBot(basic, loginStatus = status)
            val api = apiFor(bot)

            repeat(2) { assertEquals(1, api.getCount(url, user, pass).current) }

            assertEquals(1, bot.loginCalls, "login is not retried on every request ($status)")
            assertEquals<List<String?>>(listOf(basic, basic), bot.dataAuthHeaders)
        }
    }

    @Test
    fun changedCredentialsMissTheCache() = runTest {
        val bot = FakeBot(basic)
        val api = apiFor(bot)
        api.getCount(url, user, pass)

        // Same bot, password edited to a wrong value: must log in again, not reuse the old token.
        assertFailsWith<BotAuthException> { api.getCount(url, user, "edited") }
        assertEquals(2, bot.loginCalls)
    }

    @Test
    fun connectionTestAlwaysLogsInAfresh() = runTest {
        val bot = FakeBot(basic)
        val client = HttpClient(MockEngine { request -> bot.handle(this, request) }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        val api = FreqTradeApi(client)
        api.getCount(url, user, pass)

        // show_config answers like /count in the fake; the body is irrelevant here.
        runCatching { api.testConnection(url, user, pass) }

        assertEquals(2, bot.loginCalls)
        assertEquals("Bearer access-2", bot.dataAuthHeaders.last())
    }

    @Test
    fun installingTwiceOnOneClientKeepsOneInterceptor() = runTest {
        val bot = FakeBot(basic)
        val client = HttpClient(MockEngine { request -> bot.handle(this, request) }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        FreqTradeApi(client)
        val api = FreqTradeApi(client)

        api.getCount(url, user, pass)
        assertEquals(1, bot.loginCalls)
        assertEquals<List<String?>>(listOf("Bearer access-1"), bot.dataAuthHeaders)
    }
}
