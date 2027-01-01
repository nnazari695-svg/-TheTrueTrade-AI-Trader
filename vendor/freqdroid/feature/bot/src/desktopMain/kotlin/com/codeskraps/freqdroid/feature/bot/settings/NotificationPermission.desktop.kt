package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable

// Windows and Linux don't ask; macOS asks itself when the first notification is shown.
@Composable
actual fun rememberNotificationPermissionRequester(): () -> Unit = {}
