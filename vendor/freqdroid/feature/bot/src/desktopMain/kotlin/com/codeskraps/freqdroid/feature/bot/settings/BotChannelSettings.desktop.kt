package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable

// No per-app notification channels on macOS, Windows or Linux (Android's), so nothing to open.
@Composable
actual fun rememberBotChannelSettingsLauncher(): (botName: String) -> Unit = { _ -> }

@Composable
actual fun rememberAllBotsChannelSettingsLauncher(): () -> Unit = {}
