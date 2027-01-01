package com.codeskraps.freqdroid.feature.bot.di

import com.codeskraps.freqdroid.feature.bot.botsetup.BotSetupViewModel
import com.codeskraps.freqdroid.feature.bot.bots.BotsViewModel
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLinkStore
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLinkStore
import com.codeskraps.freqdroid.feature.bot.settings.BotChannelsViewModel
import com.codeskraps.freqdroid.feature.bot.settings.NtfySettingsViewModel
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import org.koin.dsl.module

val botModule = module {
    single { UiPrefs(get()) }
    single { NtfyDeepLinkStore() }
    single { WidgetDeepLinkStore() }
    factory { BotsViewModel(get(), get(), get(), get(), get(), get()) }
    factory { BotSetupViewModel(get(), get(), get(), get()) }
    factory { NtfySettingsViewModel(get(), get(), get()) }
    factory { BotChannelsViewModel(get()) }
}
