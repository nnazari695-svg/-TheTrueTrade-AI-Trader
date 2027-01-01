package com.codeskraps.freqdroid.feature.common.alerts

/** How long "Pause for an hour" pauses. */
const val PAUSE_HOUR_MS = 60 * 60_000L

/**
 * Tomorrow at 08:00 in the computer's time, for "Pause until tomorrow"; [offsetOf] is its offset
 * from UTC at a moment (summer or winter time).
 */
fun tomorrowMorning(nowMs: Long, offsetOf: (Long) -> Long): Long {
    val day = 24 * PAUSE_HOUR_MS
    val wall = nowMs + offsetOf(nowMs)
    val morning = wall - wall.mod(day) + day + 8 * PAUSE_HOUR_MS
    // The offset at 08:00 tomorrow, which a change to summer or winter time overnight moves.
    return morning - offsetOf(morning - offsetOf(nowMs))
}
