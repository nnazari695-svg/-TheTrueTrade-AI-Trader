package com.codeskraps.freqdroid.feature.common.util

data class DateParts(val year: Int, val month: Int, val day: Int)

/**
 * Today in UTC. FreqTrade's dates are UTC (its daily stats too), so a day bucket compared with
 * them has to be a UTC day: the phone's day would put the hours around midnight in the wrong one.
 */
fun todayUtcDateParts(): DateParts = utcDateParts(currentTimeMillis())

/** The UTC calendar date of a moment (H. Hinnant's civil_from_days). */
fun utcDateParts(epochMs: Long): DateParts {
    val z = epochMs.floorDiv(86_400_000L) + 719_468
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
    return DateParts(year, month, day)
}

/** The weekday of [date]: Monday is 0. */
fun weekdayOf(date: DateParts): Int =
    // 1970-01-01, day 0, was a Thursday.
    (daysFromCivil(date.year.toLong(), date.month.toLong(), date.day.toLong()) + 3).mod(7L).toInt()
