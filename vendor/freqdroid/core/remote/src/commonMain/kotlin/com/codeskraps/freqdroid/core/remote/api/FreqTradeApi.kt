package com.codeskraps.freqdroid.core.remote.api

import com.codeskraps.freqdroid.core.remote.dto.DeleteTradeResponse
import com.codeskraps.freqdroid.core.remote.dto.DailyDto
import com.codeskraps.freqdroid.core.remote.dto.StrategyDto
import com.codeskraps.freqdroid.core.remote.dto.SysInfoDto
import com.codeskraps.freqdroid.core.remote.dto.TradeCustomDataDto
import com.codeskraps.freqdroid.core.remote.dto.ForceEnterPayload
import com.codeskraps.freqdroid.core.remote.dto.ForceExitPayload
import com.codeskraps.freqdroid.core.remote.dto.ResultMsg
import com.codeskraps.freqdroid.core.remote.dto.StatusResponse
import com.codeskraps.freqdroid.core.remote.dto.AllProfitDto
import com.codeskraps.freqdroid.core.remote.dto.BalancesDto
import com.codeskraps.freqdroid.core.remote.dto.PairCandlesDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestPairHistoryRequest
import com.codeskraps.freqdroid.core.remote.dto.PairCandlesRequest
import com.codeskraps.freqdroid.core.remote.dto.PairHistoryRequest
import com.codeskraps.freqdroid.core.remote.dto.BlacklistAddPayload
import com.codeskraps.freqdroid.core.remote.dto.BlacklistDto
import com.codeskraps.freqdroid.core.remote.dto.BotConfigDto
import com.codeskraps.freqdroid.core.remote.dto.CountDto
import com.codeskraps.freqdroid.core.remote.dto.PairLocksResponseDto
import com.codeskraps.freqdroid.core.remote.dto.LockPayloadDto
import com.codeskraps.freqdroid.core.remote.dto.EntryStatsDto
import com.codeskraps.freqdroid.core.remote.dto.ExitStatsDto
import com.codeskraps.freqdroid.core.remote.dto.HealthDto
import com.codeskraps.freqdroid.core.remote.dto.LogsResponseDto
import com.codeskraps.freqdroid.core.remote.dto.MixTagStatsDto
import com.codeskraps.freqdroid.core.remote.dto.PerformanceEntryDto
import com.codeskraps.freqdroid.core.remote.dto.WhitelistDto
import com.codeskraps.freqdroid.core.remote.dto.ProfitDto
import com.codeskraps.freqdroid.core.remote.dto.TradeDetailDto
import com.codeskraps.freqdroid.core.remote.dto.TradeDto
import com.codeskraps.freqdroid.core.remote.dto.TradesResponse
import com.codeskraps.freqdroid.core.remote.dto.WalletHistoryDto
import com.codeskraps.freqdroid.domain.model.BotApiVersion
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.DemoBot
import com.codeskraps.freqdroid.core.remote.demo.DemoFreqTrade
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import com.codeskraps.freqdroid.domain.model.BotApiException
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.timeout
import com.codeskraps.freqdroid.core.remote.dto.BacktestHistoryEntryDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestResponseDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestWalletDto
import com.codeskraps.freqdroid.core.remote.dto.AvailablePairsDto
import com.codeskraps.freqdroid.core.remote.dto.BackgroundJobDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestJobDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestNotesDto
import com.codeskraps.freqdroid.core.remote.dto.BacktestRequestDto
import com.codeskraps.freqdroid.core.remote.dto.DownloadDataDto
import com.codeskraps.freqdroid.core.remote.dto.JobStartedDto
import com.codeskraps.freqdroid.core.remote.dto.StrategyListDto
import io.ktor.client.request.patch
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.ContentConvertException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun HttpResponse.checkAuth() {
    if (status == HttpStatusCode.Unauthorized) throw BotAuthException("Unauthorized: check credentials")
}

/**
 * For every call: FreqTrade reports refusals such as "force entry not enabled" as non-2xx with
 * `{"error": …}` or `{"detail": …}`, as does a server without the route. Most DTO fields have
 * defaults, so those bodies would otherwise read as an empty "success": a profit of zero.
 */
private suspend fun HttpResponse.checkSuccess() {
    checkAuth()
    if (status.isSuccess()) return
    val body = bodyAsText()
    val reason = runCatching {
        val obj = Json.parseToJsonElement(body).jsonObject
        (obj["error"] ?: obj["detail"])?.jsonPrimitive?.contentOrNull
    }.getOrNull()
        // RPC errors arrive as "Error querying /api/v1/forceenter: <reason>"
        ?.let { if (it.startsWith("Error querying ")) it.substringAfter(": ") else it }
    // FastAPI's answer for a route it doesn't have; a missing trade has a reason of its own.
    val noRoute = status == HttpStatusCode.NotFound && (reason == null || reason == "Not Found")
    val message = when {
        noRoute -> "The bot has no ${request.url.encodedPath.substringAfter("/api/v1")} (HTTP 404)"
        else -> reason ?: "Bot returned HTTP ${status.value}"
    }
    throw BotApiException(message, status.value)
}

/**
 * `/show_config`, refusing an answer that isn't a FreqTrade bot's: a web page, or JSON without
 * `dry_run`, which every bot sends and which would otherwise pass for live trading.
 */
private suspend fun HttpResponse.botConfig(): BotConfigDto {
    checkSuccess()
    return try {
        body()
    } catch (e: ContentConvertException) {
        throw notABot()
    } catch (e: NoTransformationFoundException) {
        throw notABot()
    }
}

private fun HttpResponse.notABot() =
    BotApiException("This address doesn't answer like a FreqTrade bot — check the URL", status.value)

class BotConnectionException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal inline fun <T> wrapConnectionErrors(block: () -> T): T = try {
    block()
} catch (e: BotAuthException) {
    throw e
} catch (e: BotApiException) {
    throw e
} catch (e: BotConnectionException) {
    throw e
} catch (e: HttpRequestTimeoutException) {
    throw BotConnectionException("Connection timed out — is the bot running?", e)
} catch (e: Exception) {
    val msg = e.message.orEmpty()
    darwinConnectionMessage(msg)?.let { throw BotConnectionException(it, e) }
    when {
        "UnresolvedAddressException" in e::class.simpleName.orEmpty() ||
            "UnknownHostException" in msg ->
            throw BotConnectionException("Could not resolve host — check the URL", e)
        "ConnectException" in e::class.simpleName.orEmpty() ||
            "ConnectionRefused" in msg || "Connection refused" in msg ->
            throw BotConnectionException("Connection refused — is the bot running on this address/port?", e)
        "SSLException" in e::class.simpleName.orEmpty() ||
            "CertificateException" in msg || "SSL" in msg || "TLS" in msg ->
            throw BotConnectionException("SSL/TLS error — the bot may use a self-signed certificate", e)
        "cleartext" in msg.lowercase() ->
            throw BotConnectionException("Cleartext HTTP blocked — use https:// or check network settings", e)
        else -> throw BotConnectionException("Connection failed: ${e.message ?: "unknown error"}", e)
    }
}

/**
 * iOS (Ktor's Darwin engine) reports a failed request as an `NSError` dump, which the JVM names
 * above never match: the same short messages from its `NSURLErrorDomain` code. Null for others.
 */
internal fun darwinConnectionMessage(message: String): String? {
    if ("NSURLErrorDomain" !in message) return null
    val code = Regex("""NSURLErrorDomain Code=(-?\d+)""").find(message)?.groupValues?.get(1)?.toIntOrNull()
    return when (code) {
        -1001 -> "Connection timed out — is the bot running?"
        -1003, -1006 -> "Could not resolve host — check the URL"
        -1004 -> "Could not connect — is the bot running on this address/port?"
        -1005 -> "The connection was lost — try again"
        -1009 -> "No internet connection"
        -1022 -> "Cleartext HTTP blocked — use https:// or check network settings"
        -1200, -1201, -1202, -1203, -1204, -1205, -1206 ->
            "SSL/TLS error — the bot may use a self-signed certificate"
        else -> Regex("""NSLocalizedDescription=([^,}]+)""").find(message)?.groupValues?.get(1)?.trim()
            ?.let { "Connection failed: $it" }
            ?: "Connection failed"
    }
}

/**
 * Every bot call marks its request with `botAuth(baseUrl, username, password)`; [BotAuthManager]
 * (installed on [client] here) turns that into a JWT Bearer header and handles 401 → refresh.
 */
class FreqTradeApi(private val client: HttpClient) {

    private val auth = BotAuthManager(client).install()

    // Answers every call for DemoBot.API_URL in memory; that URL never reaches the network.
    private val demo = DemoFreqTrade()

    // api_version per base URL, learned from every /show_config response. Lets version-gated
    // calls pick an endpoint without an extra round trip. In memory only: a bot that gets
    // upgraded is picked up on its next stats sync.
    private val apiVersions = MutableStateFlow<Map<String, BotApiVersion>>(emptyMap())

    /** The bot's API version if a `/show_config` for [baseUrl] has been seen this session. */
    fun knownApiVersion(baseUrl: String): BotApiVersion? = apiVersions.value[baseUrl]

    private fun BotConfigDto.rememberVersion(baseUrl: String): BotConfigDto = also { config ->
        val version = config.apiVersion ?: return@also
        apiVersions.update { it + (baseUrl to version) }
    }

    /** The token for the bot's websocket, or null when it only takes Basic auth. */
    internal suspend fun socketToken(baseUrl: String, username: String, password: String, renew: Boolean): String? =
        auth.accessToken(baseUrl, username, password, renew)

    suspend fun testConnection(baseUrl: String, username: String, password: String) = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.config().rememberVersion(baseUrl)
        // Log in afresh so the test really checks these credentials against /token/login.
        auth.forget(baseUrl, username, password)
        client.get("$baseUrl/api/v1/show_config") {
            botAuth(baseUrl, username, password)
        }.botConfig().rememberVersion(baseUrl)
    }

    suspend fun getTrades(
        baseUrl: String,
        username: String,
        password: String,
        limit: Int,
        offset: Int
    ): TradesResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.trades(limit, offset)
        client.get("$baseUrl/api/v1/trades") {
            botAuth(baseUrl, username, password)
            parameter("limit", limit)
            parameter("offset", offset)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getTradeDetail(
        baseUrl: String,
        username: String,
        password: String,
        tradeId: Int
    ): TradeDetailDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.trade(tradeId)
        client.get("$baseUrl/api/v1/trade/$tradeId") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getStatus(baseUrl: String, username: String, password: String): List<TradeDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.status()
        client.get("$baseUrl/api/v1/status") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getProfit(baseUrl: String, username: String, password: String): ProfitDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.profit()
        client.get("$baseUrl/api/v1/profit") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getAllProfit(baseUrl: String, username: String, password: String): AllProfitDto {
        if (DemoBot.isDemo(baseUrl)) return demo.allProfit()
        return try {
            client.get("$baseUrl/api/v1/profit_all") {
                botAuth(baseUrl, username, password)
            }.also { it.checkSuccess() }.body()
        } catch (_: Exception) {
            // Fall back to /profit if /profit_all not available
            AllProfitDto(all = getProfit(baseUrl, username, password))
        }
    }

    suspend fun getCount(baseUrl: String, username: String, password: String): CountDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.count()
        client.get("$baseUrl/api/v1/count") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getBalance(baseUrl: String, username: String, password: String): BalancesDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.balance()
        client.get("$baseUrl/api/v1/balance") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `/daily`: the last [timescale] UTC days' closed profit, newest first. */
    suspend fun getDaily(baseUrl: String, username: String, password: String, timescale: Int): DailyDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.daily()
        client.get("$baseUrl/api/v1/daily") {
            botAuth(baseUrl, username, password)
            parameter("timescale", timescale)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getHistoricBalance(baseUrl: String, username: String, password: String): WalletHistoryDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.historicBalance()
        client.get("$baseUrl/api/v1/historic_balance") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getConfig(baseUrl: String, username: String, password: String): BotConfigDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.config().rememberVersion(baseUrl)
        client.get("$baseUrl/api/v1/show_config") {
            botAuth(baseUrl, username, password)
        }.botConfig().rememberVersion(baseUrl)
    }

    /**
     * `GET /strategy/{name}` (API 2.47+). In trade mode the bot only answers for its active
     * strategy (an error otherwise). The response includes the strategy's source, of which only a mark is kept.
     */
    suspend fun getStrategy(baseUrl: String, username: String, password: String, strategy: String): StrategyDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.strategy()
        client.get("$baseUrl/api/v1/strategy/${strategy.encodeURLPathPart()}") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `GET /trades/{id}/custom-data`: an empty list when the strategy stored nothing on the trade. */
    suspend fun getTradeCustomData(
        baseUrl: String,
        username: String,
        password: String,
        tradeId: Int
    ): List<TradeCustomDataDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.customData(tradeId)
        client.get("$baseUrl/api/v1/trades/$tradeId/custom-data") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `GET /sysinfo`: the bot host's CPU, load and RAM. */
    suspend fun getSysInfo(baseUrl: String, username: String, password: String): SysInfoDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.sysInfo()
        client.get("$baseUrl/api/v1/sysinfo") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getHealth(baseUrl: String, username: String, password: String): HealthDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.health()
        client.get("$baseUrl/api/v1/health") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getPerformance(baseUrl: String, username: String, password: String): List<PerformanceEntryDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.performance()
        client.get("$baseUrl/api/v1/performance") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getEntries(baseUrl: String, username: String, password: String): List<EntryStatsDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.entries()
        client.get("$baseUrl/api/v1/entries") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getExits(baseUrl: String, username: String, password: String): List<ExitStatsDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.exits()
        client.get("$baseUrl/api/v1/exits") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getMixTags(baseUrl: String, username: String, password: String): List<MixTagStatsDto> = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.mixTags()
        client.get("$baseUrl/api/v1/mix_tags") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getWhitelist(baseUrl: String, username: String, password: String): WhitelistDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.whitelist()
        client.get("$baseUrl/api/v1/whitelist") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getBlacklist(baseUrl: String, username: String, password: String): BlacklistDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.blacklist()
        client.get("$baseUrl/api/v1/blacklist") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun addBlacklist(
        baseUrl: String,
        username: String,
        password: String,
        pairs: List<String>
    ): BlacklistDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.addBlacklist(pairs)
        client.post("$baseUrl/api/v1/blacklist") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(BlacklistAddPayload(blacklist = pairs))
        }.also { it.checkSuccess() }.body()
    }

    suspend fun removeBlacklist(
        baseUrl: String,
        username: String,
        password: String,
        pairs: List<String>
    ): BlacklistDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.removeBlacklist(pairs)
        client.delete("$baseUrl/api/v1/blacklist") {
            botAuth(baseUrl, username, password)
            pairs.forEach { parameter("pairs_to_delete", it) }
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getLocks(baseUrl: String, username: String, password: String): PairLocksResponseDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.locks()
        client.get("$baseUrl/api/v1/locks") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun getLogs(baseUrl: String, username: String, password: String, limit: Int = 500): LogsResponseDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.logs(limit)
        client.get("$baseUrl/api/v1/logs") {
            botAuth(baseUrl, username, password)
            parameter("limit", limit)
        }.also { it.checkSuccess() }.body()
    }

    /**
     * `GET /pair_candles` ignores `columns` and returns every column the strategy computes.
     * Filtering needs `POST` with a JSON body (API 2.35+), so [usePost] should come from the
     * bot's version; older bots fall back to `GET` and just send more data.
     */
    suspend fun getPairCandles(
        baseUrl: String,
        username: String,
        password: String,
        pair: String,
        timeframe: String,
        limit: Int = 200,
        columns: List<String>? = null,
        usePost: Boolean = false
    ): PairCandlesDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.pairCandles(pair, limit, columns)
        val post = usePost && !columns.isNullOrEmpty()
        val response = if (post) {
            client.post("$baseUrl/api/v1/pair_candles") {
                botAuth(baseUrl, username, password)
                contentType(ContentType.Application.Json)
                setBody(PairCandlesRequest(pair = pair, timeframe = timeframe, limit = limit, columns = columns))
            }
        } else {
            client.get("$baseUrl/api/v1/pair_candles") {
                botAuth(baseUrl, username, password)
                parameter("pair", pair)
                parameter("timeframe", timeframe)
                parameter("limit", limit)
            }
        }.also { it.checkSuccess() }
        Napier.d("getPairCandles status=${response.status} pair=$pair timeframe=$timeframe post=$post")
        response.body()
    }

    /** [strategy]: a webserver, which runs none, needs to know which. */
    suspend fun getPlotConfig(
        baseUrl: String,
        username: String,
        password: String,
        strategy: String? = null
    ): kotlinx.serialization.json.JsonObject = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.plotConfig()
        client.get("$baseUrl/api/v1/plot_config") {
            botAuth(baseUrl, username, password)
            parameter("strategy", strategy)
            // Loads it first, as the candles do.
            if (strategy != null) timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    suspend fun deleteLock(baseUrl: String, username: String, password: String, lockId: Int): PairLocksResponseDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.deleteLock(lockId)
        client.delete("$baseUrl/api/v1/locks/$lockId") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `POST /locks` (FreqTrade 2024.4+): locks each pair until its `until`. Returns every lock. */
    suspend fun addLocks(baseUrl: String, username: String, password: String, locks: List<LockPayloadDto>): PairLocksResponseDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.addLocks(locks)
        client.post("$baseUrl/api/v1/locks") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(locks)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun startTrading(baseUrl: String, username: String, password: String): StatusResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.start()
        client.post("$baseUrl/api/v1/start") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun stopTrading(baseUrl: String, username: String, password: String): StatusResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.stop()
        client.post("$baseUrl/api/v1/stop") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun stopBuy(baseUrl: String, username: String, password: String): StatusResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.stopBuy()
        client.post("$baseUrl/api/v1/stopbuy") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun reloadConfig(baseUrl: String, username: String, password: String): StatusResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.reloadConfig()
        client.post("$baseUrl/api/v1/reload_config") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun forceExit(
        baseUrl: String,
        username: String,
        password: String,
        payload: ForceExitPayload
    ): ResultMsg = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.forceExit(payload)
        client.post("$baseUrl/api/v1/forceexit") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(payload)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun forceEnter(
        baseUrl: String,
        username: String,
        password: String,
        payload: ForceEnterPayload
    ): kotlinx.serialization.json.JsonElement = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.forceEnter(payload)
        client.post("$baseUrl/api/v1/forceenter") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(payload)
        }.also { it.checkSuccess() }.body()
    }

    suspend fun deleteTrade(
        baseUrl: String,
        username: String,
        password: String,
        tradeId: Int
    ): DeleteTradeResponse = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.deleteTrade(tradeId)
        client.delete("$baseUrl/api/v1/trades/$tradeId") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /**
     * `DELETE /trades/{id}/open-order` (API 2.24+): cancels the trade's open entry/exit order.
     * The bot answers with the refreshed trade, which we don't need; refusals ("No open order
     * for trade_id.") come back through [checkSuccess].
     */
    suspend fun cancelOpenOrder(
        baseUrl: String,
        username: String,
        password: String,
        tradeId: Int
    ): Unit = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.cancelOpenOrder(tradeId)
        client.delete("$baseUrl/api/v1/trades/$tradeId/open-order") {
            botAuth(baseUrl, username, password)
        }.checkSuccess()
    }

    suspend fun reloadTrade(
        baseUrl: String,
        username: String,
        password: String,
        tradeId: Int
    ): TradeDto = wrapConnectionErrors {
        if (DemoBot.isDemo(baseUrl)) return@wrapConnectionErrors demo.reloadTrade(tradeId)
        client.post("$baseUrl/api/v1/trades/$tradeId/reload") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    // ── Backtests, on a webserver ──

    /** `GET /backtest/history`: the runs saved on the server, one entry per strategy in a file. */
    suspend fun getBacktestHistory(baseUrl: String, username: String, password: String): List<BacktestHistoryEntryDto> =
        wrapConnectionErrors {
            client.get("$baseUrl/api/v1/backtest/history") {
                botAuth(baseUrl, username, password)
                timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
            }.also { it.checkSuccess() }.body()
        }

    /** `GET /backtest/history/result`: one strategy's report with every trade, tens of MB for a long run. */
    suspend fun getBacktestResult(
        baseUrl: String,
        username: String,
        password: String,
        filename: String,
        strategy: String
    ): BacktestResponseDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/backtest/history/result") {
            botAuth(baseUrl, username, password)
            parameter("filename", filename)
            parameter("strategy", strategy)
            timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    /**
     * `POST /backtest/history/{file}/{strategy}/pair_history` (API 2.51): a pair's candles with the
     * indicators of the strategy saved in the result. The server works them out, so it takes a while.
     */
    suspend fun getBacktestPairHistory(
        baseUrl: String,
        username: String,
        password: String,
        filename: String,
        strategy: String,
        request: BacktestPairHistoryRequest
    ): PairCandlesDto = wrapConnectionErrors {
        client.post("$baseUrl/api/v1/backtest/history/${filename.encodeURLPathPart()}/${strategy.encodeURLPathPart()}/pair_history") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(request)
            timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    /** `POST /pair_history` (API 2.35): the same with a strategy in the server's folder, as it is now. */
    suspend fun getPairHistory(baseUrl: String, username: String, password: String, request: PairHistoryRequest): PairCandlesDto =
        wrapConnectionErrors {
            client.post("$baseUrl/api/v1/pair_history") {
                botAuth(baseUrl, username, password)
                contentType(ContentType.Application.Json)
                setBody(request)
                timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
            }.also { it.checkSuccess() }.body()
        }

    /** `GET /backtest/history/{file}/{strategy}/wallet` (API 2.48): the wallet at every candle. */
    suspend fun getBacktestWallet(
        baseUrl: String,
        username: String,
        password: String,
        filename: String,
        strategy: String
    ): BacktestWalletDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/backtest/history/${filename.encodeURLPathPart()}/${strategy.encodeURLPathPart()}/wallet") {
            botAuth(baseUrl, username, password)
            timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    /** `GET /backtest/history/{file}/market_change`: the pairs' mean move at every candle, added up. */
    suspend fun getBacktestMarketChange(baseUrl: String, username: String, password: String, filename: String): BacktestWalletDto =
        wrapConnectionErrors {
            client.get("$baseUrl/api/v1/backtest/history/${filename.encodeURLPathPart()}/market_change") {
                botAuth(baseUrl, username, password)
                timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
            }.also { it.checkSuccess() }.body()
        }

    /** `PATCH /backtest/history/{file}` (API 2.32). */
    suspend fun setBacktestNotes(baseUrl: String, username: String, password: String, filename: String, strategy: String, notes: String) {
        wrapConnectionErrors {
            client.patch("$baseUrl/api/v1/backtest/history/${filename.encodeURLPathPart()}") {
                botAuth(baseUrl, username, password)
                contentType(ContentType.Application.Json)
                setBody(BacktestNotesDto(strategy, notes))
            }.checkSuccess()
        }
    }

    /** `DELETE /backtest/history/{file}` (API 2.31): every strategy in the file goes. */
    suspend fun deleteBacktest(baseUrl: String, username: String, password: String, filename: String) {
        wrapConnectionErrors {
            client.delete("$baseUrl/api/v1/backtest/history/${filename.encodeURLPathPart()}") {
                botAuth(baseUrl, username, password)
            }.checkSuccess()
        }
    }

    /** `GET /strategies`, on a webserver: the ones in its folder, by name. It reads every file, so it can take a while. */
    suspend fun getStrategies(baseUrl: String, username: String, password: String): StrategyListDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/strategies") {
            botAuth(baseUrl, username, password)
            timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    /** `GET /available_pairs`, on a webserver: the pairs and timeframes it has candles of. */
    suspend fun getAvailablePairs(baseUrl: String, username: String, password: String): AvailablePairsDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/available_pairs") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `POST /backtest`: starts one, or 502 while another or an analysis runs. */
    suspend fun startBacktest(baseUrl: String, username: String, password: String, request: BacktestRequestDto) {
        wrapConnectionErrors {
            client.post("$baseUrl/api/v1/backtest") {
                botAuth(baseUrl, username, password)
                contentType(ContentType.Application.Json)
                setBody(request)
            }.checkSuccess()
        }
    }

    /** `GET /backtest`: how the last one is doing, with its whole result once it has ended. */
    suspend fun getBacktestJob(baseUrl: String, username: String, password: String): BacktestJobDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/backtest") {
            botAuth(baseUrl, username, password)
            timeout { requestTimeoutMillis = BIG_ANSWER_MS; socketTimeoutMillis = BIG_ANSWER_MS }
        }.also { it.checkSuccess() }.body()
    }

    /** `DELETE /backtest`: drops the last one with the candles it loaded; does nothing while one runs. */
    suspend fun resetBacktest(baseUrl: String, username: String, password: String) {
        wrapConnectionErrors {
            client.delete("$baseUrl/api/v1/backtest") { botAuth(baseUrl, username, password) }.checkSuccess()
        }
    }

    /** `GET /backtest/abort`. */
    suspend fun abortBacktest(baseUrl: String, username: String, password: String) {
        wrapConnectionErrors {
            client.get("$baseUrl/api/v1/backtest/abort") { botAuth(baseUrl, username, password) }.checkSuccess()
        }
    }

    /** `GET /background`: a webserver's jobs, backtests among them from mid-2026 on. */
    suspend fun getBackgroundJobs(baseUrl: String, username: String, password: String): List<BackgroundJobDto> = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/background") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `GET /background/{id}`. */
    suspend fun getBackgroundJob(baseUrl: String, username: String, password: String, id: String): BackgroundJobDto = wrapConnectionErrors {
        client.get("$baseUrl/api/v1/background/$id") {
            botAuth(baseUrl, username, password)
        }.also { it.checkSuccess() }.body()
    }

    /** `POST /download_data` (API 2.41): starts one, or 400 while another runs. */
    suspend fun startDownload(baseUrl: String, username: String, password: String, request: DownloadDataDto): JobStartedDto = wrapConnectionErrors {
        client.post("$baseUrl/api/v1/download_data") {
            botAuth(baseUrl, username, password)
            contentType(ContentType.Application.Json)
            setBody(request)
        }.also { it.checkSuccess() }.body()
    }

    private companion object {
        /** For answers of many MB; the client's own limit is for a bot's small ones. */
        const val BIG_ANSWER_MS = 180_000L
    }
}
