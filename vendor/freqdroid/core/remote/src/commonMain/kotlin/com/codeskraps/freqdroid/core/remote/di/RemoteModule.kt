package com.codeskraps.freqdroid.core.remote.di

import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi
import com.codeskraps.freqdroid.core.remote.api.reportFetchFailures
import com.codeskraps.freqdroid.core.remote.datasource.BacktestDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.BacktestJobDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.CandleDownloadDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.BotControlDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.BotStatsRemoteDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.PairlistActionDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.TradeActionDataSourceImpl
import com.codeskraps.freqdroid.core.remote.datasource.TradeRemoteDataSourceImpl
import com.codeskraps.freqdroid.core.remote.socket.BotSocketManager
import com.codeskraps.freqdroid.core.remote.socket.KtorBotSocketTransport
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleDownloadDataSource
import com.codeskraps.freqdroid.domain.datasource.BotControlDataSource
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.PairlistActionDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.dsl.module

val remoteModule = module {
    single {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 30_000
            }
            reportFetchFailures()
            // The bots' live sockets (BotSocketManager); pings keep NAT and proxies from dropping them.
            install(WebSockets) { pingIntervalMillis = 20_000 }
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                    // FreqTrade returns `null` for stat fields like profit_factor,
                    // sharpe, expectancy, etc. when a bot has no closed trades.
                    // Coerce those back to each property's declared default
                    // instead of throwing.
                    coerceInputValues = true
                })
            }
        }
    }
    single { FreqTradeApi(get()) }
    single<TradeRemoteDataSource> { TradeRemoteDataSourceImpl(get(), get()) }
    single<BotStatsRemoteDataSource> { BotStatsRemoteDataSourceImpl(get()) }
    single<TradeActionDataSource> { TradeActionDataSourceImpl(get(), get()) }
    single<PairlistActionDataSource> { PairlistActionDataSourceImpl(get(), get()) }
    single<BacktestDataSource> { BacktestDataSourceImpl(get()) }
    single<BacktestJobDataSource> { BacktestJobDataSourceImpl(get()) }
    single<CandleDownloadDataSource> { CandleDownloadDataSourceImpl(get()) }
    single<BotControlDataSource> { BotControlDataSourceImpl(get(), get()) }
    single<BotEventSource> {
        BotSocketManager(get(), KtorBotSocketTransport(get(), get()), CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }
}
