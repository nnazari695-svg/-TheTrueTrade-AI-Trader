package com.codeskraps.freqdroid.feature.bot.main

// A window has no history to sync with, as on Android.
internal actual fun platformNavHistory(): NavHistory? = null
