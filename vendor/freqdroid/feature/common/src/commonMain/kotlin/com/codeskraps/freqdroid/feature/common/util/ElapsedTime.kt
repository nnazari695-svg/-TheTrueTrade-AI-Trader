package com.codeskraps.freqdroid.feature.common.util

private const val DAY_MS = 86_400_000L

/**
 * The time from [start] (a FreqTrade date, UTC) to [endMs], now by default: how long a bot has been
 * trading, or a drawdown has lasted. In calendar units, the two largest: "<1d", "12d", "10mo 14d",
 * "3y 4mo".
 * Null when [start] doesn't parse or is after [endMs].
 */
fun elapsedTime(start: String, endMs: Long = currentTimeMillis()): String? {
    val startMs = parseDateToEpochMs(start) ?: return null
    if (startMs > endMs) return null
    val totalDays = (endMs - startMs) / DAY_MS
    if (totalDays < 1) return "<1d"

    val from = utcDateParts(startMs)
    // The last whole day reached, at the start's time of day: only the dates are left to compare.
    val lastDayMs = startMs + totalDays * DAY_MS
    val to = utcDateParts(lastDayMs)
    var months = (to.year - from.year) * 12 + to.month - from.month
    var days = to.day - from.day
    if (days < 0) {
        months--
        // From the start's day in the month before, or its last day when it's shorter.
        val previousMonthDays = utcDateParts(lastDayMs - to.day * DAY_MS).day
        days = previousMonthDays - minOf(from.day, previousMonthDays) + to.day
    }
    return listOf(months / 12 to "y", months % 12 to "mo", days to "d")
        .dropWhile { it.first == 0 }
        .take(2)
        .filter { it.first > 0 }
        .joinToString(" ") { (n, unit) -> "$n$unit" }
}

/** [elapsedTime] between two FreqTrade dates. Null when either doesn't parse or they're reversed. */
fun elapsedTime(start: String, end: String): String? =
    parseDateToEpochMs(end)?.let { elapsedTime(start, it) }
