package com.codeskraps.freqdroid.feature.common.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

actual fun formatEpochMillis(epochMs: Long): String {
    val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
    return sdf.format(Date(epochMs))
}

actual fun formatDateLabel(epochMs: Long): String {
    val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
    return sdf.format(Date(epochMs))
}

actual fun localUtcOffsetMs(): (epochMs: Long) -> Long {
    val zone = TimeZone.getDefault()
    return { epochMs -> zone.getOffset(epochMs).toLong() }
}
