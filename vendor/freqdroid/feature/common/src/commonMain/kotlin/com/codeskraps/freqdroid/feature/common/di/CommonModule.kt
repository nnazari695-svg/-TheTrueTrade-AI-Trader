package com.codeskraps.freqdroid.feature.common.di

import com.codeskraps.freqdroid.feature.common.alerts.AlertLinks
import com.codeskraps.freqdroid.feature.common.alerts.AlertToasts
import com.codeskraps.freqdroid.feature.common.navigation.MenuCommands
import com.codeskraps.freqdroid.feature.common.screens.botconfig.BotConfigViewModel
import com.codeskraps.freqdroid.feature.common.screens.trade.TradeViewModel
import com.codeskraps.freqdroid.feature.common.screens.tradedetail.TradeDetailViewModel
import com.codeskraps.freqdroid.feature.common.sort.ListSortStore
import org.koin.dsl.module

val commonModule = module {
    // Alerts (desktop and web): where a click on one leads, and the web's pop-ups.
    single { AlertLinks() }
    single { AlertToasts() }
    // The macOS app menu's Settings… (desktop).
    single { MenuCommands() }
    // One per app: the Bot screen and the Pairs tab share its orders as they change.
    single { ListSortStore(get()) }
    factory { TradeDetailViewModel(get(), get(), get(), get(), get()) }
    factory { TradeViewModel(get(), get(), get(), get(), get()) }
    factory { BotConfigViewModel(get(), get()) }
}
