package com.codeskraps.freqdroid.feature.common.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

actual fun formatEpochMillis(epochMs: Long): String = format(epochMs, "dd/MM HH:mm")

actual fun formatDateLabel(epochMs: Long): String = format(epochMs, "dd MMM")

// The zone and locale are read on each call, so a change in the system's settings shows.
private fun format(epochMs: Long, pattern: String): String =
    DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

actual fun localUtcOffsetMs(): (epochMs: Long) -> Long {
    val zone = TimeZone.getDefault()
    return { epochMs -> zone.getOffset(epochMs).toLong() }
}
