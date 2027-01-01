package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable

@Composable
actual fun rememberBotChannelSettingsLauncher(): (botName: String) -> Unit = { _ -> }

@Composable
actual fun rememberAllBotsChannelSettingsLauncher(): () -> Unit = {}
