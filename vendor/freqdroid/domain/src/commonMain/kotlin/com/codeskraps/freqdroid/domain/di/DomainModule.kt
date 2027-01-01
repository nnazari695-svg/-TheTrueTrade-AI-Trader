package com.codeskraps.freqdroid.domain.di

import com.codeskraps.freqdroid.domain.alerts.AlertCenter
import com.codeskraps.freqdroid.domain.alerts.AlertPrefs
import com.codeskraps.freqdroid.domain.alerts.closedTradesSince
import com.codeskraps.freqdroid.domain.analytics.ApplyShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.analytics.GetShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.analytics.SetShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.domain.usecase.RefreshWidgetsUseCase
import com.codeskraps.freqdroid.domain.usecase.FetchAndSaveTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.GetTradeCustomDataUseCase
import com.codeskraps.freqdroid.domain.usecase.GetTradeDetailUseCase
import com.codeskraps.freqdroid.domain.usecase.GetCachedTradeDetailUseCase
import com.codeskraps.freqdroid.domain.usecase.ResyncBotUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotEnabledUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotKindUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncNewBotTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import com.codeskraps.freqdroid.domain.sync.ClosedTradesGeneration
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.backtest.BacktestRunner
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.sync.syncFetchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

val domainModule = module {
    factory { FetchAndSaveTradesUseCase(get(), get(), get()) }
    factory { SyncTradesUseCase(get(), get(), get(), get()) }
    // single: the engine and every trade sync share the counters.
    single { ClosedTradesGeneration() }
    factory { ResyncBotUseCase(get(), get(), get()) }
    // single: its scope outlives the screen that starts the sync.
    single { SyncNewBotTradesUseCase(get()) }
    // Desktop and web start it (AlertCenter.start); phones never do, they have push.
    single { AlertPrefs(get()) }
    single {
        val sync: SyncTradesUseCase = get()
        AlertCenter(
            source = get(),
            bots = get(),
            prefs = get(),
            closedSince = closedTradesSince(sync, get()),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
    factory { SetBotEnabledUseCase(get(), get()) }
    factory { SetBotKindUseCase(get(), get()) }
    factory { GetTradeDetailUseCase(get()) }
    factory { GetCachedTradeDetailUseCase(get()) }
    factory { GetTradeCustomDataUseCase(get()) }
    factory { ObserveBotStatsUseCase(get(), get(), get()) }
    factory { RefreshWidgetsUseCase(get(), get(), get(), get()) }
    // Every fetch into the cache. Needs an AppLifecycle from the platform, which also starts
    // it with the app.
    single {
        SyncEngine(
            lifecycle = get(),
            bots = get(),
            fetchers = syncFetchers(get(), get(), get(), get()),
            events = get(),
            closedTrades = get(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
    // single: it keeps the opened results.
    single { BacktestResults(get(), get(), get()) }
    // single: a run goes on whatever screen is open.
    single { BacktestRunner(get(), get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    single { CandleDownloader(get(), get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    // Settings → Privacy → Usage stats (UsageStats is bound by each platform)
    factory { GetShareUsageStatsUseCase(get()) }
    factory { ApplyShareUsageStatsUseCase(get(), get()) }
    factory { SetShareUsageStatsUseCase(get(), get()) }
}
