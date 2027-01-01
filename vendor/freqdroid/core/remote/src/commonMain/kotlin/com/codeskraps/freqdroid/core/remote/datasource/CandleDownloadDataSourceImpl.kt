package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.dto.DownloadDataDto
import com.codeskraps.freqdroid.core.remote.dto.hasEnded
import com.codeskraps.freqdroid.core.remote.dto.toCandleJob
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.domain.model.StoredCandles
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class CandleDownloadDataSourceImpl(private val api: FreqTradeApi) : CandleDownloadDataSource {

    override suspend fun store(server: Bot): CandleStore = coroutineScope {
        val config = async { api.getConfig(server.apiUrl, server.username, server.password) }
        val candles = async { api.getAvailablePairs(server.apiUrl, server.username, server.password).pairInterval }
        val says = config.await()
        CandleStore(
            stored = candles.await().mapNotNull { entry -> if (entry.size < 2) null else StoredCandles(entry[0], entry[1]) }.distinct(),
            exchange = says.exchange,
            futures = says.tradingMode == "futures",
            canDownload = says.apiVersion?.supports(ApiFeature.DOWNLOAD_DATA) == true,
            canPrepend = says.apiVersion?.supports(ApiFeature.DOWNLOAD_PREPEND) == true
        )
    }

    override suspend fun start(server: Bot, request: CandleRequest, earlier: Boolean): String = api.startDownload(
        server.apiUrl, server.username, server.password,
        DownloadDataDto(request.pairs, request.timeframes, request.timerange, prepend = true.takeIf { earlier })
    ).jobId

    override suspend fun job(server: Bot, id: String): CandleJob = try {
        api.getBackgroundJob(server.apiUrl, server.username, server.password, id).toCandleJob()
    } catch (e: BotApiException) {
        if (e.statusCode == 404) CandleJob.Unknown else throw e
    }

    override suspend fun running(server: Bot): String? = try {
        api.getBackgroundJobs(server.apiUrl, server.username, server.password)
            .firstOrNull { it.category == "download_data" && !it.hasEnded }?.id?.ifBlank { null }
    } catch (e: BotApiException) {
        // A server from before the route.
        if (e.statusCode == 404) null else throw e
    }
}
