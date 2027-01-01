package com.codeskraps.freqdroid.feature.backtest.di

import com.codeskraps.freqdroid.feature.backtest.BacktestViewModel
import com.codeskraps.freqdroid.feature.backtest.BacktestCandlesViewModel
import com.codeskraps.freqdroid.feature.backtest.BacktestNewViewModel
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import org.koin.dsl.module
import kotlin.time.Duration.Companion.minutes

val backtestModule = module {
    factory { BacktestViewModel(get(), get(), get(), get(), get(), get(), get()) }
    factory {
        val engine = get<SyncEngine>()
        val needed = listOf(SyncKind.General, SyncKind.Balance, SyncKind.Pairlist)
        BacktestNewViewModel(get(), get(), get(), get(), get(), get(), refresh = { engine.refreshAll(needed, it, maxAge = 1.minutes) })
    }
    factory { BacktestCandlesViewModel(get(), get(), get(), get(), get()) }
}
