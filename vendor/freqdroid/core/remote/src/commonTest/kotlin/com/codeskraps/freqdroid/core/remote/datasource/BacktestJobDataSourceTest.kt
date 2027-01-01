package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.backtest.codePrint
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestParameterChoice
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestValue
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Answers as FreqTrade 2026.11's webserver gave them. */
class BacktestJobDataSourceTest {

    private val server = Bot(id = 7, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)
    private var sent: String? = null
    private val asked = mutableListOf<HttpMethod>()

    private fun dataSource(vararg routes: Pair<String, String>): BacktestJobDataSourceImpl {
        val bodies = routes.toMap()
        val type = headersOf(HttpHeaders.ContentType, "application/json")
        val client = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/v1")
            if (path == "/backtest") asked += request.method
            if (request.method == HttpMethod.Post && path == "/backtest") sent = (request.body as TextContent).text
            bodies[path]?.let { respond(it, HttpStatusCode.OK, type) } ?: respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, type)
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }) }
        }
        return BacktestJobDataSourceImpl(FreqTradeApi(client))
    }

    @Test
    fun aRequestLeavesOutWhatTheServerDecidesButAlwaysHasATimerange() = runTest {
        val source = dataSource("/backtest" to "{}")
        source.start(server, BacktestRequest("S", ""))
        assertEquals("""{"strategy":"S","timerange":"","enable_protections":false}""", sent)
        // The candles of the run before go first.
        assertEquals(listOf(HttpMethod.Delete, HttpMethod.Post), asked)
        val fast = BacktestParameter("fast", "buy", BacktestParameter.Type.IntParameter, null)
        source.start(
            server, BacktestRequest(
                "S", "20260101-", "5m", "1m", -1, "unlimited", 500.0, protections = true, reuse = false,
                parameters = listOf(BacktestParameterChoice(fast, BacktestValue("5", "5")))
            )
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"strategy":"S","timerange":"20260101-","enable_protections":true,"timeframe":"5m","timeframe_detail":"1m",
                "max_open_trades":-1,"stake_amount":"unlimited","dry_run_wallet":500.0,"backtest_cache":"none",
                "strategy_params":[{"param_type":"IntParameter","name":"fast","space":"buy","value":5}]}"""
            ), Json.parseToJsonElement(sent!!)
        )
    }

    @Test
    fun aJobIsRunningThenSaved() = runTest {
        assertEquals(
            BacktestJob.Running("backtest", 0.5, 4607),
            dataSource("/backtest" to """{"status":"running","running":true,"status_msg":"Backtest running","step":"backtest","progress":0.5,"trade_count":4607.0,"backtest_result":null}""").job(server)
        )
        assertEquals(
            BacktestJob.Ended("backtest-result-1", "S", 0.12),
            dataSource("/backtest" to """{"status":"ended","running":false,"status_msg":"Backtest ended","step":"finished","progress":1.0,"backtest_result":
                {"metadata":{"S":{"run_id":"x","filename":"backtest-result-1"}},"strategy":{"S":{"trades":[{"pair":"A/B"}],"profit_total":0.12}},"strategy_comparison":[]}}""").job(server)
        )
        // A server that's set not to export.
        val unsaved = dataSource("/backtest" to """{"status":"ended","running":false,"backtest_result":{"metadata":{"S":{"run_id":"x"}},"strategy":{"S":{}}}}""").job(server)
        assertEquals(BacktestJob.Ended(null, "S", null), unsaved)
    }

    @Test
    fun aFailureSaysWhyEvenBeforeTheFirstBacktest() = runTest {
        assertEquals(
            BacktestJob.Failed("No data found. Terminating."),
            dataSource("/backtest" to """{"status":"error","running":false,"status_msg":"Backtest failed with No data found. Terminating.","step":"","progress":0.0}""").job(server)
        )
        val none = """{"status":"not_started","running":false,"status_msg":"Backtest not yet executed","step":"","progress":0.0}"""
        assertEquals(
            BacktestJob.Failed("Impossible to load Strategy"),
            dataSource("/backtest" to none, "/background" to """[{"job_category":"pairlist","running":false,"error":"x"},{"job_category":"backtest","running":false,"error":"Impossible to load Strategy"},{"job_category":"download_data","running":true,"error":null}]""").job(server)
        )
        // An exception without a message ends in an empty result.
        val silent = """{"status":"ended","running":false,"backtest_result":{"metadata":{},"strategy":{},"strategy_comparison":[]}}"""
        assertEquals(BacktestJob.Failed(""), dataSource("/backtest" to silent).job(server))
        // An older server has no list of jobs.
        assertEquals(BacktestJob.None, dataSource("/backtest" to none).job(server))
        assertFalse(dataSource().isRunning(server))
    }

    @Test
    fun setupIsWhatTheServerHas() = runTest {
        val setup = dataSource(
            "/show_config" to """{"dry_run":true,"stake_currency":"USDT","stake_amount":"100","max_open_trades":3.0,"timeframe":null,"strategy":null,"api_version":2.51}""",
            "/strategies" to """{"strategies":["A","A","B"]}""",
            "/available_pairs" to """{"length":1,"pairs":["X/Y"],"pair_interval":[["X/Y","1h","spot"],["X/Y","5m","spot"],["Z/Y","1h","spot"],["Z/Y","1d","spot"]]}"""
        ).setup(server)
        assertEquals(listOf("A", "B"), setup.strategies)
        assertEquals(listOf("5m", "1h", "1d"), setup.timeframes)
        assertEquals(StoredCandles("X/Y", "1h"), setup.candles.first())
        assertEquals("100", setup.stakeAmount)
        assertEquals(3, setup.maxOpenTrades)
        assertEquals("", setup.timeframe)
        assertTrue(setup.takesParameters)
    }

    @Test
    fun parametersKeepTheirTypes() = runTest {
        val strategy = dataSource(
            "/strategy/S" to """{"strategy":"S","timeframe":"5m","code":"…","params":[
                {"load":true,"optimize":true,"name":"on","space":"buy","param_type":"BooleanParameter","value":true,"opt_range":[true,false]},
                {"load":true,"optimize":true,"name":"gap","space":"buy","param_type":"DecimalParameter","value":0.0,"low":0.0,"high":1.0,"decimals":2},
                {"load":false,"optimize":true,"name":"fixed","space":"sell","param_type":"IntParameter","value":2,"low":1,"high":5},
                {"load":true,"optimize":true,"name":"kind","space":"sell","param_type":"CategoricalParameter","value":"1","opt_range":["1",1,null,"",1]},
                {"load":true,"optimize":true,"name":"new","space":"sell","param_type":"FutureParameter","value":2}]}"""
        ).strategy(server, "S")
        assertEquals(listOf("gap", "on", "kind"), strategy.parameters.map { it.name })
        assertEquals("0.00" to "1.00", strategy.parameters[0].let { it.low to it.high })
        assertEquals(BacktestValue("On", "true"), strategy.parameters[1].value)
        assertEquals(listOf("\"1\"", "1", "null", "\"\""), strategy.parameters[2].options!!.map { it.json })
        // Told apart where they'd read alike.
        assertEquals(listOf("\"1\"", "1", "–", "\"\""), strategy.parameters[2].options!!.map { it.text })
    }

    @Test
    fun timeframesInMinutes() {
        assertEquals(listOf(5, 240, 1440, 10080, 43200), listOf("5m", "4h", "1d", "1w", "1M").map(::timeframeMinutes))
        assertNull(timeframeMinutes(""))
        assertNull(timeframeMinutes("h"))
    }

    @Test
    fun ofTheSourceOnlyAMarkIsKept() = runTest {
        val strategy = dataSource("/strategy/S" to """{"strategy":"S","timeframe":"5m","code":"class S: pass\n","params":[]}""").strategy(server, "S")
        assertEquals(codePrint("class S: pass"), strategy.code)
        assertTrue(strategy.saysParameters)
        // Before API 2.47 it doesn't say which parameters there are.
        val old = dataSource("/strategy/S" to """{"strategy":"S","timeframe":"5m","code":"class S: pass"}""").strategy(server, "S")
        assertEquals(strategy.code, old.code)
        assertFalse(old.saysParameters)
    }
}
