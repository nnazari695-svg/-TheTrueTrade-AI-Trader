package com.codeskraps.freqdroid.feature.common.util

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone

actual fun formatEpochMillis(epochMs: Long): String {
    val formatter = NSDateFormatter()
    formatter.dateFormat = "dd/MM HH:mm"
    // NSDate reference date is 2001-01-01; convert from Unix epoch
    val unixToRef = 978307200.0 // seconds between 1970-01-01 and 2001-01-01
    val date = NSDate(timeIntervalSinceReferenceDate = epochMs / 1000.0 - unixToRef)
    return formatter.stringFromDate(date)
}

actual fun formatDateLabel(epochMs: Long): String {
    val formatter = NSDateFormatter()
    formatter.dateFormat = "dd MMM"
    val unixToRef = 978307200.0
    val date = NSDate(timeIntervalSinceReferenceDate = epochMs / 1000.0 - unixToRef)
    return formatter.stringFromDate(date)
}

actual fun localUtcOffsetMs(): (epochMs: Long) -> Long {
    val zone = NSTimeZone.localTimeZone
    val unixToRef = 978307200.0
    return { epochMs ->
        val date = NSDate(timeIntervalSinceReferenceDate = epochMs / 1000.0 - unixToRef)
        zone.secondsFromGMTForDate(date) * 1000L
    }
}
