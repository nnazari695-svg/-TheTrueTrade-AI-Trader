package com.codeskraps.freqdroid.core.notifications.fcm

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal actual val relayDispatcher: CoroutineDispatcher = Dispatchers.IO
