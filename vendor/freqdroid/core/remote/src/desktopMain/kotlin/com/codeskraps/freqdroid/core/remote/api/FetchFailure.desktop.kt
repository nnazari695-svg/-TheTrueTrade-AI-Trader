package com.codeskraps.freqdroid.core.remote.api

// OkHttp throws IOExceptions for a bot it can't reach, as on Android.
internal actual fun isFetchFailure(cause: Throwable): Boolean = false
