package com.codeskraps.freqdroid.core.notifications.fcm

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

// As on Android: OkHttp's cleanup reads from the socket when a call is cancelled, so it must
// never run on the UI thread.
internal actual val relayDispatcher: CoroutineDispatcher = Dispatchers.IO
