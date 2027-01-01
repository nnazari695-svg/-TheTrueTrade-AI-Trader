package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.datasource.ChartStrategy
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.NoCandlesException
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.WalletPoint
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BacktestDataSourceTest {

    private val server = Bot(id = 7, name = "lab", apiUrl = "http://lab", username = "u", password = "p", kind = BotKind.BACKTEST)

    private fun dataSource(vararg routes: Pair<String, String>): BacktestDataSourceImpl {
        val bodies = routes.toMap()
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val client = HttpClient(MockEngine { request ->
            val body = bodies[request.url.encodedPath.removePrefix("/api/v1/backtest/history")]
            if (body != null) respond(body, HttpStatusCode.OK, json)
            else respond("""{"detail":"Not Found"}""", HttpStatusCode.NotFound, json)
        }) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true })
            }
        }
        return BacktestDataSourceImpl(FreqTradeApi(client))
    }

    @Test
    fun runsAreNewestFirstAndSurviveMissingFields() = runTest {
        val runs = dataSource(
            "" to """[
                {"filename":"old","strategy":"A","run_id":"1","backtest_start_time":1000},
                {"filename":"new","strategy":"B","run_id":"2","backtest_start_time":2000,"notes":null,
                 "backtest_start_ts":500,"backtest_end_ts":900,"timeframe":"5m","timeframe_detail":null}]"""
        ).runs(server)
        assertEquals(listOf("new", "old"), runs.map { it.filename })
        assertEquals(500_000L, runs[0].fromMs)
        assertEquals("", runs[0].notes)
        assertNull(runs[1].fromMs)
    }

    @Test
    fun aResultReadsLikeABotsTrades() = runTest {
        val result = dataSource("/result" to RESULT).result(server, "file", "Sample")
        // Numbered by when they opened, whatever order the file has them in.
        assertEquals(listOf("BTC/USDT:USDT", "ETH/USDT:USDT"), result.trades.map { it.pair })
        assertEquals(listOf(1, 2), result.trades.map { it.tradeId })
        assertTrue(result.trades.all { it.botId == BACKTEST_BOT_ID && !it.isOpen })
        assertEquals("2026-01-01 10:00:00", result.trades[0].openDate)
        // 2 at 100, then 1 at 90, each at 0.1 %; out at 110.
        assertEquals(0.29, result.trades[0].feeOpenCost!!, 1e-9)
        assertEquals(0.33, result.trades[0].feeCloseCost!!, 1e-9)
        assertEquals("USDT", result.trades[0].feeOpenCurrency)
        // An order that never filled isn't a fill.
        assertEquals(listOf("1-1", "1-2", "1-4"), result.fills.filter { it.tradeId == 1 }.map { it.orderId })
        assertEquals(1_767_225_600_000L, result.fromMs)
    }

    @Test
    fun theRunsFiguresAreFreqTradesOwn() = runTest {
        val result = dataSource("/result" to RESULT).result(server, "file", "Sample")
        assertEquals(1.234, result.info.sharpe)
        assertEquals(30.0, result.info.profitClosedCoin)
        assertEquals(2.5, result.info.maxDrawdownPct, 1e-9)
        assertEquals("2026-01-02 12:00:00", result.info.maxDrawdownStart)
        // What the report doesn't split is worked out: the short lost 10.
        assertEquals(40.0, result.info.longInfo!!.profitClosedCoin, 1e-9)
        assertEquals(-10.0, result.info.shortInfo!!.profitClosedCoin, 1e-9)
        assertEquals(1000.0, result.balance.startingCapital)
        assertEquals(1030.0, result.balance.total)
        assertEquals(listOf(1000.0, 1040.0, 1030.0), result.equity.points.map { it.totalQuote })
        assertEquals(12, result.report.rejectedSignals)
        assertEquals(-0.05, result.report.marketChange)
        assertEquals("4% from 0 min, 1% from 60 min", result.settings.first { it.name == "ROI" }.value)
        assertEquals("unlimited", result.settings.first { it.name == "Stake" }.value)
        // Hidden with the other amounts; "unlimited" isn't one.
        assertEquals(listOf("Starting balance"), result.settings.filter { it.isAmount }.map { it.name })
    }

    @Test
    fun calmarIsWorkedOutNotTheSavedOne() = runTest {
        // What an older FreqTrade saved, 5.2 times too high.
        val saved = RESULT.replace("\"sharpe\":1.234", "\"sharpe\":1.234,\"calmar\":2980.5")
        val result = dataSource("/result" to saved).result(server, "file", "Sample")
        // 3 % in 2 days, scaled to a year, over 10 lost from 1,040.
        assertEquals(0.03 / 2 * 365 / (10.0 / 1040.0), result.info.calmar, 1e-9)
    }

    @Test
    fun aRunWithoutTradesOpens() = runTest {
        val result = dataSource(
            "/result" to """{"backtest_result":{"strategy":{"Sample":{"trades":[],"best_pair":null,"starting_balance":1000,
                "stake_currency":"USDT","sharpe":-100,"max_drawdown_account":0.0,"drawdown_start":"1970-01-01 00:00:00+00:00"}}}}"""
        ).result(server, "file", "Sample")
        assertEquals(0, result.info.tradeCount)
        assertEquals(0.0, result.info.sharpe)
        assertEquals(1000.0, result.balance.total)
    }

    @Test
    fun aDeletedRunSaysSo() = runTest {
        val source = dataSource("/result" to """{"backtest_result":{"strategy":{}}}""")
        assertEquals("The server has no such backtest any more", assertFailsWith<BotApiException> { source.result(server, "f", "S") }.message)
    }

    @Test
    fun oneStakeIsWrittenOneWay() = runTest {
        suspend fun stake(json: String) = dataSource(
            "/result" to RESULT.replace("\"stake_amount\":\"unlimited\"", "\"stake_amount\":$json")
        ).result(server, "f", "Sample").settings.first { it.name == "Stake" }.value
        assertEquals("100 USDT", stake("100.0"))
        assertEquals("100 USDT", stake("100"))
        assertEquals("0.0005 USDT", stake("0.0005"))
    }

    @Test
    fun theWalletIsReadByItsColumns() = runTest {
        val source = dataSource(
            "/file/Sample/wallet" to """{"columns":["date","__date_ts","total_quote"],"length":3,
                "data":[["2026-01-01T00:00:00Z",1000,10.0],["x",2000,null],["2026-01-01T00:10:00Z",3000,12]]}"""
        )
        val wallet = source.equity(server, "file", "Sample", "USDT")!!
        assertEquals(listOf(WalletPoint(1000, 10.0), WalletPoint(3000, 12.0)), wallet.points)
        assertNull(source.equity(server, "older-file", "Sample", "USDT"))
    }

    @Test
    fun theMarketsMovesMultiply() = runTest {
        val source = dataSource(
            "/file/market_change" to """{"columns":["date","mean","rel_mean","count","__date_ts"],"length":3,
                "data":[["2026-01-01T00:00:00Z",10.0,0.0,2,1000],["x",5.0,-0.5,2,2000],["y",7.5,0.0,2,3000]]}"""
        )
        // Down a half and up a half: FreqTrade's sum says nothing happened.
        assertEquals(listOf(1000L to 1.0, 2000L to 0.5, 3000L to 0.75), source.market(server, "file")!!.map { it.timestampMs to it.totalQuote })
        assertNull(source.market(server, "older-file"))
    }

    // ── A pair's candles ──

    private val askedOf = mutableListOf<Pair<String, String>>()

    /** The answers by path: a status and a body. */
    private fun charts(
        vararg routes: Pair<String, Pair<HttpStatusCode, String>>,
        pairHistory: ((body: String) -> Pair<HttpStatusCode, String>)? = null
    ): BacktestDataSourceImpl {
        val answers = routes.toMap()
        val client = HttpClient(MockEngine { request ->
            val path = request.url.fullPath.removePrefix("/api/v1")
            val sent = (request.body as? TextContent)?.text ?: ""
            if ("token" !in path) askedOf += path to sent
            val (status, body) = answers[path] ?: pairHistory?.takeIf { path == "/pair_history" }?.invoke(sent) ?: (HttpStatusCode.NotFound to """{"detail":"Not Found"}""")
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }) }
        }
        return BacktestDataSourceImpl(FreqTradeApi(client))
    }

    private suspend fun result() = dataSource("/result" to RESULT).result(server, "file", "Sample")

    @Test
    fun aPairsCandlesComeWithTheSavedStrategy() = runTest {
        val source = charts("/backtest/history/file/Sample/pair_history" to (HttpStatusCode.OK to CANDLES))
        val chart = source.candles(server, result(), "BTC/USDT:USDT", 1_767_261_600_000L..1_767_268_800_000L, listOf("ema"))
        assertEquals(ChartStrategy.Saved, chart.strategy)
        assertEquals(listOf(1_767_261_600_000L, 1_767_261_900_000L), chart.candles.candles.map { it.timestamp })
        assertEquals(listOf(1.5, null), chart.candles.indicatorData["ema"])
        assertEquals(listOf("ema", "rsi", "enter_long"), chart.candles.availableColumns)
        assertEquals("""{"pair":"BTC/USDT:USDT","columns":["ema"],"timerange":"1767261600-1767268800"}""", askedOf.single().second)
    }

    @Test
    fun aResultWithoutItsStrategyUsesTheServers() = runTest {
        val source = charts(
            "/backtest/history/file/Sample/pair_history" to
                (HttpStatusCode.UnprocessableEntity to """{"detail":"Backtest result file cannot be replayed: no strategy"}"""),
            "/pair_history" to (HttpStatusCode.OK to CANDLES)
        )
        val chart = source.candles(server, result(), "BTC/USDT:USDT", 0L..1_000L, emptyList())
        assertEquals(ChartStrategy.Current, chart.strategy)
        assertEquals(2, chart.candles.candles.size)
        assertEquals(
            """{"pair":"BTC/USDT:USDT","timeframe":"5m","columns":[],"timerange":"0-1","strategy":"Sample"}""",
            askedOf.last().second
        )
    }

    @Test
    fun missingDataIsSaidInWords() = runTest {
        val none = HttpStatusCode.BadGateway to """{"detail":"No data for X, 5m in 0-1 found."}"""
        val source = charts("/backtest/history/file/Sample/pair_history" to none, "/pair_history" to none)
        val error = assertFailsWith<BotApiException> { source.candles(server, result(), "X", 0L..1_000L, emptyList()) }
        assertEquals("The server has no 5m candles of X for this time. They can be downloaded there.", error.message)
    }

    @Test
    fun aStrategyThatDoesntLoadLeavesTheCandles() = runTest {
        val broken = HttpStatusCode.BadGateway to """{"detail":"Impossible to load Strategy 'Sample'."}"""
        val source = charts("/backtest/history/file/Sample/pair_history" to broken) { body ->
            if ("strategy" in body) broken else HttpStatusCode.OK to CANDLES
        }
        val chart = source.candles(server, result(), "BTC/USDT:USDT", 0L..1_000L, emptyList())
        assertEquals(ChartStrategy.None("Impossible to load Strategy 'Sample'."), chart.strategy)
        assertEquals(2, chart.candles.candles.size)
    }

    @Test
    fun anOlderServerSaysWhyTheStrategyDoesntLoad() = runTest {
        val broken = HttpStatusCode.BadGateway to """{"detail":"Impossible to load Strategy 'Sample'."}"""
        val source = charts("/backtest/history/file/Sample/pair_history" to broken) { body ->
            if ("strategy" in body) broken else HttpStatusCode.UnprocessableEntity to """{"detail":[{"msg":"Field required"}]}"""
        }
        val error = assertFailsWith<BotApiException> { source.candles(server, result(), "BTC/USDT:USDT", 0L..1_000L, emptyList()) }
        assertEquals("Impossible to load Strategy 'Sample'.", error.message)
    }

    @Test
    fun otherCandlesComeWithoutAStrategy() = runTest {
        val source = charts(
            "/available_pairs" to (HttpStatusCode.OK to """{"length":4,"pairs":["BTC/USDT:USDT"],"pair_interval":[
                ["BTC/USDT:USDT","1h","futures"],["BTC/USDT:USDT","1h","funding_rate"],["BTC/USDT:USDT","8h","mark"],["BTC/USDT","5m","spot"]]}""")
        ) { body -> if ("4h" in body) HttpStatusCode.BadGateway to """{"error":"No data for BTC/USDT:USDT, 4h in 1-2 found."}""" else HttpStatusCode.OK to CANDLES }
        val result = result()
        val futures = result.copy(info = result.info.copy(tradingMode = "futures"))
        assertEquals(listOf(StoredCandles("BTC/USDT:USDT", "1h")), source.stored(server, futures), "no funding rates or mark prices")
        assertEquals(listOf(StoredCandles("BTC/USDT", "5m")), source.stored(server, result.copy(info = result.info.copy(tradingMode = "spot"))))
        assertTrue(source.storedCandles(server, futures, StoredCandles("BTC/USDT:USDT", "1h"), 0L..7_200_000L).candles.isNotEmpty())
        val sent = askedOf.last { it.first == "/pair_history" }.second
        assertTrue("\"timeframe\":\"1h\"" in sent && "0-7200" in sent && "Sample" !in sent, sent)
        val none = assertFailsWith<NoCandlesException> { source.storedCandles(server, futures, StoredCandles("BTC/USDT:USDT", "4h"), 1_000L..2_000L) }
        assertEquals("The server has no 4h candles of BTC/USDT:USDT for this time. They can be downloaded there.", none.message)
    }

    @Test
    fun aStrategysPlotIsAskedForByName() = runTest {
        val source = charts(
            "/plot_config?strategy=Sample" to
                (HttpStatusCode.OK to """{"main_plot":{"ema":{"color":"red"}},"subplots":{"RSI":{"rsi":{"type":"bar"}}}}""")
        )
        val plot = source.plotConfig(server, "Sample")
        assertEquals("red", plot.mainPlot["ema"]?.color)
        assertEquals(setOf("rsi"), plot.subplots["RSI"]?.keys)
    }

    private companion object {
        const val CANDLES = """{"strategy":"Sample","pair":"BTC/USDT:USDT","timeframe":"5m","length":2,
            "columns":["date","open","high","low","close","volume","ema","enter_long","__date_ts"],
            "all_columns":["date","open","high","low","close","volume","ema","rsi","enter_long"],
            "data":[["2026-01-01T10:00:00Z",1,2,0.5,1.5,10,1.5,1,1767261600000],["2026-01-01T10:05:00Z",1.5,2,1,1.8,9,null,0,1767261900000]],
            "annotations":null}"""
        const val RESULT = """{"status":"ended","backtest_result":{"metadata":{},"strategy_comparison":[{"max_drawdown_abs":"25"}],"strategy":{"Sample":{
            "trades":[
              {"pair":"ETH/USDT:USDT","stake_amount":100.0,"amount":1.0,"open_date":"2026-01-02 10:00:00+00:00","close_date":"2026-01-02 12:00:00+00:00",
               "open_rate":100.0,"close_rate":110.0,"fee_open":0.001,"fee_close":0.001,"profit_ratio":-0.1,"profit_abs":-10.0,"exit_reason":"stop_loss",
               "is_open":false,"enter_tag":"","leverage":1.0,"is_short":true,"orders":[
                 {"amount":1.0,"safe_price":100.0,"ft_order_side":"sell","order_filled_timestamp":1767348000000,"ft_is_entry":true},
                 {"amount":1.0,"safe_price":110.0,"ft_order_side":"buy","order_filled_timestamp":1767355200000,"ft_is_entry":false}]},
              {"pair":"BTC/USDT:USDT","stake_amount":290.0,"amount":3.0,"open_date":"2026-01-01 10:00:00+00:00","close_date":"2026-01-01 12:00:00+00:00",
               "open_rate":96.67,"close_rate":110.0,"fee_open":0.001,"fee_close":0.001,"profit_ratio":0.138,"profit_abs":40.0,"exit_reason":"roi",
               "is_open":false,"enter_tag":"dip","leverage":1.0,"is_short":false,"orders":[
                 {"amount":2.0,"safe_price":100.0,"ft_order_side":"buy","order_filled_timestamp":1767261600000,"ft_is_entry":true},
                 {"amount":1.0,"safe_price":90.0,"ft_order_side":"buy","order_filled_timestamp":1767265200000,"ft_is_entry":true},
                 {"amount":5.0,"safe_price":80.0,"ft_order_side":"buy","order_filled_timestamp":null,"ft_is_entry":true},
                 {"amount":3.0,"safe_price":110.0,"ft_order_side":"sell","order_filled_timestamp":1767268800000,"ft_is_entry":false}]}],
            "best_pair":{"key":"BTC/USDT:USDT","profit_total_abs":40.0},
            "trade_count_short":1,"total_volume":830.0,"profit_mean":0.019,"profit_total":0.03,"profit_total_abs":30.0,"sharpe":1.234,"profit_factor":null,
            "backtest_start_ts":1767225600000,"backtest_end_ts":1767398400000,"market_change":-0.05,"stake_amount":"unlimited","stake_currency":"USDT",
            "starting_balance":1000,"final_balance":1030.0,"rejected_signals":12,"max_open_trades":3,"max_open_trades_setting":3,"timeframe":"5m",
            "pairlist":["BTC/USDT:USDT","ETH/USDT:USDT"],"minimal_roi":{"60":0.01,"0":0.04},"stoploss":-0.1,
            "max_drawdown_account":0.025,"max_drawdown_abs":25.0,"drawdown_start":"2026-01-02 12:00:00","drawdown_end":"2026-01-02 12:00:00",
            "csum_min":1000.0,"csum_max":1040.0,"wallet_stats":{"max_drawdown_account":0.03,"max_drawdown_abs":31.0}}}}}"""
    }
}
