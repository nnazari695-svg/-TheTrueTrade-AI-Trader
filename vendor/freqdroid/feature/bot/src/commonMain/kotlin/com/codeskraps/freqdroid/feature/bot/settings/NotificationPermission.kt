package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.runtime.Composable

/**
 * Returns a lambda that, when invoked, requests the POST_NOTIFICATIONS permission on
 * Android 13+ (nothing on older versions) and notification authorization on iOS.
 */
@Composable
expect fun rememberNotificationPermissionRequester(): () -> Unit
