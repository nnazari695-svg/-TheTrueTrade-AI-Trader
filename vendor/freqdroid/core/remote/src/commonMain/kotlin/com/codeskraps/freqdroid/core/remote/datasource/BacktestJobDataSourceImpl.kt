package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.dto.toBacktestStrategy
import com.codeskraps.freqdroid.core.remote.dto.toDomain
import com.codeskraps.freqdroid.core.remote.dto.toDto
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class BacktestJobDataSourceImpl(private val api: FreqTradeApi) : BacktestJobDataSource {

    override suspend fun setup(server: Bot): BacktestSetup = coroutineScope {
        val config = async { api.getConfig(server.apiUrl, server.username, server.password) }
        val strategies = async { api.getStrategies(server.apiUrl, server.username, server.password).strategies }
        val candles = async { api.getAvailablePairs(server.apiUrl, server.username, server.password).pairInterval }
        val says = config.await()
        BacktestSetup(
            // Two files can have a strategy of the same name; FreqTrade lists both.
            strategies = strategies.await().distinct(),
            candles = candles.await().mapNotNull { c -> c.getOrNull(1)?.let { StoredCandles(c[0], it) } }.distinct(),
            timeframes = candles.await().mapNotNull { it.getOrNull(1) }.distinct().sortedBy { timeframeMinutes(it) ?: Int.MAX_VALUE },
            stakeCurrency = says.stakeCurrency,
            stakeAmount = says.stakeAmountRaw?.jsonPrimitive?.contentOrNull.orEmpty(),
            maxOpenTrades = says.maxOpenTrades,
            timeframe = says.timeframe,
            takesParameters = says.apiVersion?.supports(ApiFeature.BACKTEST_PARAMETERS) == true
        )
    }

    override suspend fun strategy(server: Bot, name: String): BacktestStrategy =
        api.getStrategy(server.apiUrl, server.username, server.password, name).toBacktestStrategy()

    override suspend fun start(server: Bot, request: BacktestRequest) {
        // FreqTrade keeps the candles it loaded and uses them again for the same dates, also when newer ones were
        // downloaded since: "from 1 March" would end where it did the last time.
        try {
            api.resetBacktest(server.apiUrl, server.username, server.password)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Starting says what's wrong, if anything is.
        }
        api.startBacktest(server.apiUrl, server.username, server.password, request.toDto())
    }

    override suspend fun job(server: Bot): BacktestJob = withContext(Dispatchers.Default) {
        when (val job = api.getBacktestJob(server.apiUrl, server.username, server.password).toDomain()) {
            // One that fails before its first backtest was set up leaves no trace there, only in the list of jobs.
            BacktestJob.None -> jobs(server).lastOrNull()?.error?.let { BacktestJob.Failed(it) } ?: job
            else -> job
        }
    }

    override suspend fun isRunning(server: Bot): Boolean = jobs(server).any { it.running }

    private suspend fun jobs(server: Bot) = try {
        api.getBackgroundJobs(server.apiUrl, server.username, server.password).filter { it.category == "backtest" }
    } catch (e: BotApiException) {
        // A server from before the route.
        if (e.statusCode == 404) emptyList() else throw e
    }

    override suspend fun stop(server: Bot) = api.abortBacktest(server.apiUrl, server.username, server.password)
}
