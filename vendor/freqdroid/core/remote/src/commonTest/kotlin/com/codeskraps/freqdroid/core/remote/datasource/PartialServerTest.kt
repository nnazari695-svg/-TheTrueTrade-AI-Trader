package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.BotApiException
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

/** A server with only some of FreqTrade's routes: what it lacks is an error, never zeros. */
class PartialServerTest {

    private val bot = Bot(id = 1, name = "bot", apiUrl = "http://bot", username = "u", password = "p")

    /** Answers [routes] (path after `/api/v1`) with 200; any other with FastAPI's 404. */
    private fun dataSource(
        vararg routes: Pair<String, String>,
        contentType: String = "application/json",
        missing: Pair<HttpStatusCode, String> = HttpStatusCode.NotFound to """{"detail":"Not Found"}""",
    ): BotStatsRemoteDataSourceImpl {
        val bodies = routes.toMap()
        val client = HttpClient(MockEngine { request ->
            val body = bodies[request.url.encodedPath.removePrefix("/api/v1")]
            if (body != null) respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, contentType))
            else respond(missing.second, missing.first, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            // As in RemoteModule.
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true })
            }
        }
        return BotStatsRemoteDataSourceImpl(FreqTradeApi(client))
    }

    private suspend fun BotStatsRemoteDataSourceImpl.test() = testConnection(bot.apiUrl, bot.username, bot.password)

    @Test
    fun theConnectionTestFailsWithoutShowConfig() = runTest {
        val e = assertFailsWith<BotApiException> { dataSource().test() }
        assertEquals(404, e.statusCode)
        assertEquals("The bot has no /show_config (HTTP 404)", e.message)
    }

    @Test
    fun theConnectionTestFailsOnJsonThatIsNotABots() = runTest {
        val e = assertFailsWith<BotApiException> { dataSource("/show_config" to """{"status":"ok"}""").test() }
        assertEquals("This address doesn't answer like a FreqTrade bot — check the URL", e.message)
    }

    @Test
    fun theConnectionTestFailsOnAWebPage() = runTest {
        val source = dataSource("/show_config" to "<html></html>", contentType = "text/html")
        val e = assertFailsWith<BotApiException> { source.test() }
        assertEquals("This address doesn't answer like a FreqTrade bot — check the URL", e.message)
    }

    @Test
    fun aWebserverIsABacktestServer() = runTest {
        // FreqTrade 2026.11's answer in webserver mode without a strategy: many fields are null.
        val config = """{"version":"2026.11","strategy_version":null,"api_version":2.51,"dry_run":true,
            "trading_mode":"spot","margin_mode":"","short_allowed":false,"stake_currency":"USDT","stake_amount":"100",
            "available_capital":null,"max_open_trades":3.0,"minimal_roi":{},"stoploss":null,"stoploss_on_exchange":false,
            "trailing_stop":null,"trailing_only_offset_is_reached":null,"unfilledtimeout":null,"order_types":null,
            "use_custom_stoploss":null,"timeframe":null,"timeframe_ms":0,"timeframe_min":0,"exchange":"binance",
            "strategy":null,"force_entry_enable":false,"bot_name":"freqtrade","state":"","runmode":"webserver",
            "position_adjustment_enable":false,"max_entry_position_adjustment":-1}"""
        val source = dataSource("/show_config" to config)
        assertEquals(BotKind.BACKTEST, source.test())
        assertEquals(BotKind.BACKTEST, source.fetchBotKind(bot))
    }

    @Test
    fun anythingElseIsATradingBot() = runTest {
        assertEquals(BotKind.TRADING, dataSource("/show_config" to """{"dry_run":true,"runmode":"dry_run"}""").test())
        assertEquals(BotKind.TRADING, dataSource("/show_config" to """{"dry_run":true}""").test())
    }

    @Test
    fun dryRunIsAllTheConnectionTestNeeds() = runTest {
        dataSource("/show_config" to """{"dry_run":true}""").test()
    }

    @Test
    fun missingProfitIsAnError() = runTest {
        val e = assertFailsWith<BotApiException> {
            dataSource("/show_config" to """{"dry_run":true}""").fetchGeneralInfo(bot)
        }
        assertEquals("The bot has no /profit (HTTP 404)", e.message)
    }

    @Test
    fun profitStandsInForAMissingProfitAll() = runTest {
        val info = dataSource(
            "/show_config" to """{"dry_run":true}""",
            "/profit" to """{"profit_closed_coin":12.5}""",
        ).fetchGeneralInfo(bot)
        assertEquals(12.5, info.profitClosedCoin)
        assertEquals(false, info.isLive)
    }

    @Test
    fun calmarIsTheSameWhicheverFormulaTheBotHas() = runTest {
        // The eight trades of PeriodProfitStatsTest: before FreqTrade 2026.12, from it, and a bot that lacks the dates.
        suspend fun calmar(sent: String, rest: String) = dataSource(
            "/show_config" to """{"dry_run":true}""",
            "/profit" to """{"calmar":$sent,"closed_trade_count":8,"profit_closed_ratio":0.046$rest}""",
        ).fetchGeneralInfo(bot).calmar
        val figures = ""","max_drawdown":0.018532065349914657,"first_trade_timestamp":1767348000000,"latest_trade_timestamp":1771578000000"""
        assertEquals(18.874942434210524, calmar("98.79596407578947", figures), 1e-9)
        assertEquals(18.874942434210524, calmar("18.874942434210524", figures), 1e-9)
        assertEquals(7.5, calmar("7.5", ""))
        // Nothing lost yet: FreqTrade's stand-in stays.
        assertEquals(-100.0, calmar("-100.0", figures.replace("0.018532065349914657", "0.0")))
    }

    @Test
    fun missingBalanceAndLogsAreErrors() = runTest {
        assertEquals(404, assertFailsWith<BotApiException> { dataSource().fetchBalanceInfo(bot) }.statusCode)
        assertEquals(404, assertFailsWith<BotApiException> { dataSource().fetchLogs(bot, 10) }.statusCode)
    }

    @Test
    fun aBotsOwnReasonIsKept() = runTest {
        val source = dataSource(
            missing = HttpStatusCode.BadGateway to """{"error":"Error querying /api/v1/balance: Error getting current tickers."}"""
        )
        val e = assertFailsWith<BotApiException> { source.fetchBalanceInfo(bot) }
        assertEquals("Error getting current tickers.", e.message)
    }
}
