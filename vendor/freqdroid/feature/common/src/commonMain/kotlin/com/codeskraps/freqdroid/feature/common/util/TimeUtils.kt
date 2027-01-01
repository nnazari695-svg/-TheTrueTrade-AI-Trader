package com.codeskraps.freqdroid.feature.common.util

import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** Formats epoch millis to local time as "dd/MM HH:mm". */
expect fun formatEpochMillis(epochMs: Long): String

/** Formats epoch millis to local date as "dd MMM" (e.g. "09 Mar"). */
expect fun formatDateLabel(epochMs: Long): String

/**
 * The phone's time zone offset from UTC at a moment (epoch ms), DST included, in milliseconds.
 * The zone is read when this is called: call it again to follow a change.
 */
expect fun localUtcOffsetMs(): (epochMs: Long) -> Long

/** "UTC+1", "UTC-5", "UTC+5:30", or "UTC" for no offset. */
fun utcOffsetLabel(offsetMs: Long): String {
    if (offsetMs == 0L) return "UTC"
    val minutes = kotlin.math.abs(offsetMs) / 60_000L
    val sign = if (offsetMs < 0) "-" else "+"
    val h = minutes / 60
    val m = minutes % 60
    return if (m == 0L) "UTC$sign$h" else "UTC$sign$h:${m.toString().padStart(2, '0')}"
}

fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    val days = totalSeconds / 86400
    val hours = (totalSeconds % 86400) / 3600
    val minutes = (totalSeconds % 3600) / 60

    return buildString {
        if (days > 0) append("${days}d ")
        if (days > 0 || hours > 0) append("${hours}h ")
        append("${minutes}m")
    }
}

/** Parses "YYYY-MM-DD HH:MM:SS" (or with 'T' separator) as UTC to epoch millis, or null on failure. */
@OptIn(ExperimentalTime::class)
fun parseDateToEpochMs(dateStr: String): Long? {
    val s = dateStr.take(19).replace('T', ' ')
    if (s.length < 19) return null
    return try {
        Instant.parse(s.replace(' ', 'T') + "Z").toEpochMilliseconds()
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * A time from the bot in [zone] (Settings → Appearance → Time zone), short: "Dec 4, 09:30", with
 * the year only when it isn't this year's ("Dec 4 2025, 09:30") and seconds only with [seconds]
 * ("Dec 4, 09:30:15", the Trade screen's open and close dates). In the phone's time it's plain,
 * as every other time on the phone, with the offset at that moment (summer or winter). In UTC
 * it's marked, so it isn't read as the phone's time: "Dec 4, 09:30 UTC". Without [withZone] the
 * mark is left off, for a time shown next to one that has it.
 * [offsetOf] is the phone's offset from UTC at a moment and [nowMs] says which year is this
 * year; tests pass fixed ones.
 */
fun formatBotTime(
    epochMs: Long,
    zone: DisplayTimeZone,
    seconds: Boolean = false,
    withZone: Boolean = true,
    offsetOf: (Long) -> Long = localUtcOffsetMs(),
    nowMs: Long = currentTimeMillis()
): String {
    fun wall(ms: Long) = ms + if (zone == DisplayTimeZone.UTC) 0L else offsetOf(ms)
    val time = formatWallTime(wall(epochMs), seconds, thisYear = civil(wall(nowMs)).year)
    return if (withZone && zone == DisplayTimeZone.UTC) "$time UTC" else time
}

/**
 * A FreqTrade date ("yyyy-MM-dd HH:mm:ss", always UTC: `open_date`, `close_date`,
 * `lock_end_time`, the drawdown dates) as [formatBotTime] writes it. One that doesn't parse is
 * shown as it came, marked UTC with [withZone] whatever [zone] is; a blank one stays blank.
 */
fun formatBotTime(
    utcDate: String,
    zone: DisplayTimeZone,
    seconds: Boolean = false,
    withZone: Boolean = true,
    offsetOf: (Long) -> Long = localUtcOffsetMs(),
    nowMs: Long = currentTimeMillis()
): String {
    if (utcDate.isBlank()) return ""
    return parseDateToEpochMs(utcDate)?.let { formatBotTime(it, zone, seconds, withZone, offsetOf, nowMs) }
        ?: utcDate.replace('T', ' ').take(if (seconds) 19 else 16).let { if (withZone) "$it UTC" else it }
}

val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

internal class Civil(val year: Long, val month: Long, val day: Long, val secOfDay: Long)

/** The calendar date and time of day of [wallMs] read as UTC (Howard Hinnant's civil_from_days). */
internal fun civil(wallMs: Long): Civil {
    val wallSec = wallMs.floorDiv(1000L)
    val days = wallSec.floorDiv(86_400L)
    val secOfDay = wallSec - days * 86_400L
    val z = days + 719_468
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yoe + era * 400 + if (month <= 2) 1 else 0
    return Civil(year, month, day, secOfDay)
}

/** The other way: days from 1970-01-01 to a calendar date (Howard Hinnant's days_from_civil). */
internal fun daysFromCivil(year: Long, month: Long, day: Long): Long {
    val y = if (month <= 2) year - 1 else year
    val era = y.floorDiv(400L)
    val yoe = y - era * 400
    val doy = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097 + doe - 719_468
}

/** "Dec 4, 09:30[:15]", or "Dec 4 2025, 09:30" outside [thisYear], of [wallMs] read as UTC. */
private fun formatWallTime(wallMs: Long, seconds: Boolean, thisYear: Long): String {
    val c = civil(wallMs)
    fun Long.p2() = toString().padStart(2, '0')
    return buildString {
        append(MONTHS[(c.month - 1).toInt()]).append(' ').append(c.day)
        if (c.year != thisYear) append(' ').append(c.year)
        append(", ").append((c.secOfDay / 3600).p2()).append(':').append((c.secOfDay % 3600 / 60).p2())
        if (seconds) append(':').append((c.secOfDay % 60).p2())
    }
}

/** Computes duration string between openDate and closeDate (or now if closeDate is null). */
fun tradeDuration(openDate: String, closeDate: String?): String? {
    val openMs = parseDateToEpochMs(openDate) ?: return null
    val endMs = closeDate?.let { parseDateToEpochMs(it) } ?: currentTimeMillis()
    val durationMs = endMs - openMs
    return if (durationMs > 0) formatDuration(durationMs) else null
}

/**
 * How long ago [timestampMs] was, short to fit a bar's subtitle (the Bot screen's and the
 * chart's): "now" under 5 s, then "12s ago", "3m ago", "2h ago", "1d ago".
 */
fun formatAgo(timestampMs: Long, nowMs: Long = currentTimeMillis()): String {
    val deltaSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        deltaSec < 5 -> "now"
        deltaSec < 60 -> "${deltaSec}s ago"
        deltaSec < 3600 -> "${deltaSec / 60}m ago"
        deltaSec < 86_400 -> "${deltaSec / 3600}h ago"
        else -> "${deltaSec / 86_400}d ago"
    }
}
