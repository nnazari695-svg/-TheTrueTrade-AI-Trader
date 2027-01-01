package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.StoredCandles
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Answers as FreqTrade 2026.11's webserver gives them. */
class CandleDownloadDataSourceTest {

    private val server = Bot(id = 7, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)
    private var sent: String? = null

    private fun dataSource(vararg routes: Pair<String, String>): CandleDownloadDataSourceImpl {
        val bodies = routes.toMap()
        val type = headersOf(HttpHeaders.ContentType, "application/json")
        val client = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/v1")
            if (path == "/download_data") sent = (request.body as TextContent).text
            bodies[path]?.let { respond(it, HttpStatusCode.OK, type) } ?: respond("""{"detail":"Job not found."}""", HttpStatusCode.NotFound, type)
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }) }
        }
        return CandleDownloadDataSourceImpl(FreqTradeApi(client))
    }

    @Test
    fun prependIsOnlySentForTheOlderCandles() = runTest {
        val source = dataSource("/download_data" to """{"status":"Data Download started in background.","job_id":"ab"}""")
        val request = CandleRequest(listOf("A/U"), listOf("1h"), "20260101-")
        assertEquals("ab", source.start(server, request, earlier = false))
        assertEquals("""{"pairs":["A/U"],"timeframes":["1h"],"timerange":"20260101-"}""", sent)
        source.start(server, request, earlier = true)
        assertEquals("""{"pairs":["A/U"],"timeframes":["1h"],"timerange":"20260101-","prepend_data":true}""", sent)
    }

    @Test
    fun aJobsProgressIsThePairsWithThePartOfTheOneItsOn() = runTest {
        fun job(status: String, tasks: String, error: String = "null") =
            """{"job_id":"ab","job_category":"download_data","status":"$status","running":false,"progress":null,"progress_tasks":$tasks,"error":$error}"""
        suspend fun read(body: String) = dataSource("/background/ab" to body).job(server, "ab")
        assertEquals(CandleJob.Running(), read(job("pending", "{}")))
        assertEquals(
            CandleJob.Running("Downloading B/U", 0.375),
            read(job("pending", """{"0":{"progress":1.0,"total":2.0,"description":"Timeframe 1h spot"},"1":{"progress":1.0,"total":4.0,"description":"Downloading B/U"}}"""))
        )
        // The pair is counted already, its timeframes not yet begun again.
        assertEquals(
            CandleJob.Running("Downloading B/U", 0.5),
            read(job("pending", """{"0":{"progress":2.0,"total":2.0,"description":"Timeframe"},"1":{"progress":2.0,"total":4.0,"description":"Downloading B/U"}}"""))
        )
        assertEquals(CandleJob.Ended, read(job("success", "{}")))
        assertEquals(CandleJob.Failed("no such exchange"), read(job("failed", "{}", "\"no such exchange\"")))
        assertEquals(CandleJob.Unknown, dataSource().job(server, "ab"))
    }

    @Test
    fun theOneRunningIsFoundEvenBeforeItBegan() = runTest {
        val list = """[{"job_id":"a","job_category":"download_data","status":"success","running":false},
            {"job_id":"b","job_category":"backtest","status":"pending","running":true},
            {"job_id":"c","job_category":"download_data","status":"pending","running":false}]"""
        assertEquals("c", dataSource("/background" to list).running(server))
        assertNull(dataSource().running(server))
    }

    @Test
    fun theStoreSaysWhatTheServerCanDo() = runTest {
        suspend fun store(api: String, mode: String) = dataSource(
            "/show_config" to """{"dry_run":true,"exchange":"binance","trading_mode":"$mode","api_version":$api}""",
            "/available_pairs" to """{"length":1,"pairs":["X/Y"],"pair_interval":[["X/Y","1h","spot"],["X/Y","5m","spot"]]}"""
        ).store(server)
        val now = store("2.51", "spot")
        assertEquals(listOf(StoredCandles("X/Y", "1h"), StoredCandles("X/Y", "5m")), now.stored)
        assertEquals(listOf("5m", "1h"), now.timeframes)
        assertTrue(now.canDownload && now.canPrepend && !now.futures)
        assertEquals("binance", now.exchange)
        val older = store("2.42", "futures")
        assertTrue(older.canDownload && !older.canPrepend && older.futures)
        assertFalse(store("2.4", "spot").canDownload)
    }
}
