package com.codeskraps.freqdroid.domain.ntfy

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How long after a push the widgets' figures are fetched. A bot sends its webhook while it's still
 * saving the trade, and an entry and its fill come together: each push starts the wait again, so
 * they're one fetch.
 */
val PUSH_WIDGET_REFRESH_DELAY: Duration = 5.seconds

/** Brings the home-screen widgets up to date when the push relay delivers a bot's message. */
fun interface PushWidgetRefresh {
    /** Returns at once; does nothing without a widget on the home screen. */
    fun onPush()
}
