package com.codeskraps.freqdroid.domain.usecase

import kotlin.time.Duration.Companion.minutes

/** An hour, less what a 15-minute run can come early. */
private val SCREEN_OFF_INTERVAL = 55.minutes

/**
 * Whether a background run should fetch the widgets' figures. Nobody sees them with the screen
 * off, so then about once an hour is enough. Not never: nothing wakes the app when the phone is
 * picked up, and the widget would show figures from hours ago until the next run.
 *
 * @param lastMs when a background run last fetched them, 0 if never.
 */
fun isWidgetRefreshDue(screenOn: Boolean, lastMs: Long, nowMs: Long): Boolean {
    val age = nowMs - lastMs
    // Below 0 the clock was set back.
    return screenOn || age < 0 || age >= SCREEN_OFF_INTERVAL.inWholeMilliseconds
}
