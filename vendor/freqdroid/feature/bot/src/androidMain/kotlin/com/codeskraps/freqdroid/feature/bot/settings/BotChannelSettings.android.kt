package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable
import com.codeskraps.freqdroid.domain.ntfy.BotChannelSettings
import org.koin.compose.koinInject

@Composable
actual fun rememberBotChannelSettingsLauncher(): (botName: String) -> Unit {
    val channelSettings: BotChannelSettings = koinInject()
    return channelSettings::open
}

@Composable
actual fun rememberAllBotsChannelSettingsLauncher(): () -> Unit {
    val channelSettings: BotChannelSettings = koinInject()
    return channelSettings::openAllBots
}
