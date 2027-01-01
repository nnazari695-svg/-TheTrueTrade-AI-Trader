package com.codeskraps.freqdroid.core.notifications.fcm

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual val relayDispatcher: CoroutineDispatcher = Dispatchers.Default
