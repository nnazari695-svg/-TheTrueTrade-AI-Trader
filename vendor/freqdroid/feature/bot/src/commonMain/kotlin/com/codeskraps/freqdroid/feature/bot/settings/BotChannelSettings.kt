package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable

/**
 * Returns a launcher that opens the OS-level notification settings page for
 * [botName]'s per-bot channel.
 *
 * Android: deep-links into Settings → Apps → FreqDroid → Notifications →
 * "<bot name>". iOS / Web: returns a no-op (those platforms don't expose
 * per-channel system controls; the on-screen action is hidden by callers).
 */
@Composable
expect fun rememberBotChannelSettingsLauncher(): (botName: String) -> Unit

/**
 * The same for the one channel every bot shares while alerts are grouped (Settings →
 * Notifications → One group for all bots). A no-op on iOS and web.
 */
@Composable
expect fun rememberAllBotsChannelSettingsLauncher(): () -> Unit
