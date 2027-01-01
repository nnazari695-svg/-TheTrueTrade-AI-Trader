package com.codeskraps.freqdroid.feature.trade.di

import com.codeskraps.freqdroid.feature.trade.overview.BotOverviewViewModel
import org.koin.dsl.module

val tradeModule = module {
    factory { BotOverviewViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}
