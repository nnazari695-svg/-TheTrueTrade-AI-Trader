package com.codeskraps.freqdroid.feature.common.util

import com.codeskraps.freqdroid.domain.model.Trade

enum class BucketPeriod { DAY, WEEK, MONTH }
enum class BucketMode { ABSOLUTE, RELATIVE }

data class ProfitBucket(
    val label: String,
    val profitAbs: Double,  // sum of profit in stake currency
    /**
     * FreqTrade's `rel_profit` in percent: [profitAbs] over the balance at the period's start.
     * Null while a bot's balance ([buildProfitBuckets]' `totalStakes`) isn't known.
     */
    val profitPct: Double?,
    val tradeCount: Int
)

/**
 * The last [bucketCount] UTC days, weeks or months up to [today], as FreqTrade's close dates are UTC.
 *
 * Each bucket's percentage is FreqTrade's (`/daily`, `/weekly`, `/monthly`): its profit over the
 * balance at its start, which FreqTrade finds by taking off from each bot's [totalStakes] (by bot
 * id, every bot in scope) the profit closed since that start. Several bots: their profits over
 * their balances added up. 0 when that balance isn't above 0, as FreqTrade; null without a
 * balance for every bot.
 */
fun buildProfitBuckets(
    trades: List<Trade>,
    period: BucketPeriod,
    bucketCount: Int = 20,
    today: DateParts = todayUtcDateParts(),
    totalStakes: Map<Long, Double>? = null
): List<ProfitBucket> {
    val keys = (bucketCount - 1 downTo 0).map { stepsBack -> bucketKeyAndLabel(today, period, stepsBack) }
    val byKey = trades.groupBy { trade -> trade.closeDate?.let { bucketKeyForDate(it, period) } }
    val inBucket = keys.map { (key, _) -> byKey[key].orEmpty() }

    // Each bot's balance at each bucket's start: newest first, as FreqTrade walks back.
    val startBalances = DoubleArray(keys.size)
    if (totalStakes != null) {
        totalStakes.forEach { (botId, stake) ->
            var balance = stake
            for (i in keys.indices.reversed()) {
                balance -= inBucket[i].filter { it.botId == botId }.sumOf { it.profitAbs }
                startBalances[i] += balance
            }
        }
    }

    return keys.mapIndexed { i, (_, label) ->
        val bucket = inBucket[i]
        val profitAbs = bucket.sumOf { it.profitAbs }
        ProfitBucket(
            label = label,
            profitAbs = profitAbs,
            profitPct = totalStakes?.let { stakes ->
                // Only the bots with a balance: a disabled bot's old trades stay out, as on Stats.
                val profit = bucket.filter { it.botId in stakes }.sumOf { it.profitAbs }
                if (startBalances[i] > 0) profit / startBalances[i] * 100.0 else 0.0
            },
            tradeCount = bucket.size
        )
    }
}

internal fun bucketKeyForDate(closeDate: String, period: BucketPeriod): String {
    // closeDate format: "2024-01-15 10:30:00" or "2024-01-15T10:30:00"
    val parts = closeDate.trim().split(" ", "T")
    val datePart = parts[0]  // "2024-01-15"
    val dateSplit = datePart.split("-")
    if (dateSplit.size < 3) return ""
    val year = dateSplit[0].toIntOrNull() ?: return ""
    val month = dateSplit[1].toIntOrNull() ?: return ""
    val day = dateSplit[2].toIntOrNull() ?: return ""

    return when (period) {
        BucketPeriod.DAY -> "$year-${month.pad()}-${day.pad()}"
        BucketPeriod.MONTH -> "$year-${month.pad()}"
        BucketPeriod.WEEK -> isoWeekKey(isoWeek(year, month, day))
    }
}

internal fun bucketKeyAndLabel(
    today: DateParts,
    period: BucketPeriod,
    stepsBack: Int
): Pair<String, String> {
    return when (period) {
        BucketPeriod.DAY -> {
            val (year, month, day) = subtractDays(today, stepsBack)
            val key = "$year-${month.pad()}-${day.pad()}"
            val label = "${month.pad()}/${day.pad()}"
            key to label
        }
        BucketPeriod.MONTH -> {
            var year = today.year
            var month = today.month - stepsBack
            while (month <= 0) { month += 12; year-- }
            val key = "$year-${month.pad()}"
            val label = "${month.pad()}/$year"
            key to label
        }
        BucketPeriod.WEEK -> {
            val daysBack = stepsBack * 7
            val (year, month, day) = subtractDays(today, daysBack)
            val week = isoWeek(year, month, day)
            isoWeekKey(week) to "W${week.week.pad()}"
        }
    }
}

internal fun subtractDays(from: DateParts, days: Int): DateParts {
    var year = from.year
    var month = from.month
    var day = from.day - days

    while (day <= 0) {
        month--
        if (month <= 0) { month = 12; year-- }
        day += daysInMonth(year, month)
    }
    return DateParts(year, month, day)
}

/** An ISO-8601 week: [weekYear] differs from the calendar year around New Year. */
internal data class IsoWeek(val weekYear: Int, val week: Int)

internal fun isoWeekKey(w: IsoWeek): String = "${w.weekYear}-W${w.week.pad()}"

/**
 * ISO-8601 week of a date: weeks start on Monday and week 1 is the one containing the
 * year's first Thursday. Dec 29-31 can fall in week 1 of the next week-year, and Jan 1-3
 * in week 52 or 53 of the previous one.
 */
internal fun isoWeek(year: Int, month: Int, day: Int): IsoWeek {
    var doy = day
    for (m in 1 until month) doy += daysInMonth(year, m)
    val week = (doy - isoDayOfWeek(year, month, day) + 10) / 7
    return when {
        week < 1 -> IsoWeek(year - 1, isoWeeksInYear(year - 1))
        week > isoWeeksInYear(year) -> IsoWeek(year + 1, 1)
        else -> IsoWeek(year, week)
    }
}

/** 53 when the year starts on a Thursday, or is a leap year starting on a Wednesday. */
internal fun isoWeeksInYear(year: Int): Int {
    fun p(y: Int) = (y + y.floorDiv(4) - y.floorDiv(100) + y.floorDiv(400)).mod(7)
    return if (p(year) == 4 || p(year - 1) == 3) 53 else 52
}

/** Monday = 1 ... Sunday = 7. */
internal fun isoDayOfWeek(year: Int, month: Int, day: Int): Int =
    (daysSinceEpoch(year, month, day) + 3).mod(7L).toInt() + 1  // 1970-01-01 was a Thursday

/** Days from 1970-01-01 in the proleptic Gregorian calendar (H. Hinnant's days_from_civil). */
internal fun daysSinceEpoch(year: Int, month: Int, day: Int): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = y.floorDiv(400L)
    val yoe = y - era * 400
    val mp = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097 + doe - 719_468
}

fun daysInMonth(year: Int, month: Int): Int = when (month) {
    1, 3, 5, 7, 8, 10, 12 -> 31
    4, 6, 9, 11 -> 30
    2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    else -> 30
}

private fun Int.pad(): String = if (this < 10) "0$this" else "$this"
