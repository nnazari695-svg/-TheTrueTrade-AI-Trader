package com.codeskraps.freqdroid.core.notifications.fcm

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

// OkHttp's cleanup handler reads from the socket when a call is cancelled, so it must never
// run on the main thread (see FcmRelayClient).
internal actual val relayDispatcher: CoroutineDispatcher = Dispatchers.IO
