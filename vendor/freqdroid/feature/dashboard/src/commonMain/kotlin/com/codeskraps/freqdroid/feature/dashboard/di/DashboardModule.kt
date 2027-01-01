package com.codeskraps.freqdroid.feature.dashboard.di

import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestCompareViewModel
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestSession
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestResultViewModel
import com.codeskraps.freqdroid.feature.dashboard.stats.StatsPeriodViewModel
import com.codeskraps.freqdroid.feature.dashboard.balance.BalanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.botcomparison.DashboardViewModel
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartViewModel
import com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit.CumulativeProfitViewModel
import com.codeskraps.freqdroid.feature.dashboard.general.GeneralViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ClosedTradesViewModel
import com.codeskraps.freqdroid.feature.dashboard.logs.LogsViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceRowViewModel
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.ProfitDistributionViewModel
import com.codeskraps.freqdroid.feature.dashboard.profitovertime.ProfitOverTimeViewModel
import com.codeskraps.freqdroid.feature.dashboard.notifications.NotificationViewModel
import com.codeskraps.freqdroid.feature.dashboard.pairs.PairsViewModel
import com.codeskraps.freqdroid.feature.dashboard.timing.TimingViewModel
import com.codeskraps.freqdroid.feature.dashboard.tradeslog.TradesLogViewModel
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.WalletHistoryViewModel
import org.koin.dsl.module
import com.codeskraps.freqdroid.feature.dashboard.insights.CanShortViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.ScalingViewModel
import com.codeskraps.freqdroid.feature.dashboard.insights.MarketViewModel

val dashboardModule = module {
    factory { DashboardViewModel(get(), get(), get(), get(), get()) }
    factory { PairsViewModel(get(), get(), get(), get(), get(), get(), get()) }
    factory { ProfitOverTimeViewModel(get(), get(), get(), get(), get()) }
    factory { CumulativeProfitViewModel(get(), get(), get(), get()) }
    factory { ProfitDistributionViewModel(get(), get(), get(), get()) }
    factory { TimingViewModel(get(), get(), get(), get()) }
    factory { TradesLogViewModel(get(), get(), get()) }
    factory { ClosedTradesViewModel(get(), get(), get()) }
    factory { StatsPeriodViewModel(get()) }
    factory { MarketViewModel(get(), get(), get(), get(), get()) }
    factory { CanShortViewModel(get(), get(), get(), get()) }
    factory { ScalingViewModel(get(), get(), get(), get()) }
    factory { GeneralViewModel(get(), get(), get(), get(), get()) }
    factory { PerformanceViewModel(get(), get(), get(), get(), get()) }
    factory { PerformanceRowViewModel(get(), get()) }
    factory { BalanceViewModel(get(), get(), get(), get()) }
    factory { WalletHistoryViewModel(get(), get(), get(), get()) }
    factory { ChartViewModel(get(), get(), get(), get(), get(), get(), get(), engine = get()) }
    factory { LogsViewModel(get(), get()) }
    factory { NotificationViewModel(get(), get(), get(), get()) }
    factory { BacktestCompareViewModel(get(), get(), get(), get(), get(), get(), get()) }
    factory {
        val app = getKoin()
        BacktestResultViewModel(get(), openSession = { serverId, result -> BacktestSession.open(serverId, result, app) })
    }
}
