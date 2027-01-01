package com.codeskraps.freqdroid.feature.common.util

import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BucketingUtilsTest {

    /** Expected values from Python's `date.isocalendar()`, around every New Year 2019-2028. */
    private val isoWeeks = listOf(
        "2019-12-29" to "2019-W52", "2019-12-30" to "2020-W01", "2020-01-01" to "2020-W01",
        "2020-01-05" to "2020-W01", "2020-06-15" to "2020-W25", "2020-12-31" to "2020-W53",
        // 2021 starts on a Friday and 2022 on a Saturday: the old formula was a week ahead.
        "2021-01-01" to "2020-W53", "2021-01-03" to "2020-W53", "2021-01-04" to "2021-W01",
        "2021-01-10" to "2021-W01", "2021-06-15" to "2021-W24", "2021-12-31" to "2021-W52",
        "2022-01-01" to "2021-W52", "2022-01-02" to "2021-W52", "2022-01-03" to "2022-W01",
        "2022-06-15" to "2022-W24", "2022-12-31" to "2022-W52",
        "2023-01-01" to "2022-W52", "2023-01-02" to "2023-W01", "2023-06-15" to "2023-W24",
        "2023-12-31" to "2023-W52",
        "2024-01-01" to "2024-W01", "2024-06-15" to "2024-W24", "2024-12-29" to "2024-W52",
        // Dec 30-31 2024 belong to week-year 2025.
        "2024-12-30" to "2025-W01", "2024-12-31" to "2025-W01", "2025-01-05" to "2025-W01",
        "2025-06-15" to "2025-W24", "2025-12-28" to "2025-W52", "2025-12-29" to "2026-W01",
        "2025-12-31" to "2026-W01", "2026-01-04" to "2026-W01", "2026-01-05" to "2026-W02",
        "2026-06-15" to "2026-W25", "2026-12-28" to "2026-W53", "2026-12-31" to "2026-W53",
        // 2027 starts on a Friday, inside 2026-W53.
        "2027-01-01" to "2026-W53", "2027-01-03" to "2026-W53", "2027-01-04" to "2027-W01",
        "2027-06-15" to "2027-W24", "2027-12-31" to "2027-W52",
        "2028-01-01" to "2027-W52", "2028-01-02" to "2027-W52", "2028-01-03" to "2028-W01",
    )

    @Test
    fun weekKeysMatchIso8601() {
        for ((date, expected) in isoWeeks) {
            assertEquals(expected, bucketKeyForDate("$date 10:30:00", BucketPeriod.WEEK), date)
            assertEquals(expected, bucketKeyForDate("${date}T10:30:00", BucketPeriod.WEEK), date)
        }
    }

    @Test
    fun everyDayOf2020Through2027MapsToAWeekOfItsOwnOrAnAdjacentYear() {
        var previous: IsoWeek? = null
        for (year in 2020..2027) for (month in 1..12) for (day in 1..daysInMonth(year, month)) {
            val week = isoWeek(year, month, day)
            assertTrue(week.weekYear in year - 1..year + 1)
            assertTrue(week.week in 1..isoWeeksInYear(week.weekYear))
            // Weeks change only on Mondays, and always to the next week.
            val p = previous
            if (p != null && p != week) {
                assertEquals(1, isoDayOfWeek(year, month, day), "$year-$month-$day")
                val next = if (p.week == isoWeeksInYear(p.weekYear)) IsoWeek(p.weekYear + 1, 1)
                    else IsoWeek(p.weekYear, p.week + 1)
                assertEquals(next, week, "$year-$month-$day")
            }
            previous = week
        }
    }

    @Test
    fun weeksInYear() {
        val long = setOf(2015, 2020, 2026, 2032)
        for (year in 2015..2032) {
            assertEquals(if (year in long) 53 else 52, isoWeeksInYear(year), "$year")
        }
    }

    @Test
    fun dayOfWeek() {
        assertEquals(4, isoDayOfWeek(1970, 1, 1))  // Thursday
        assertEquals(5, isoDayOfWeek(2021, 1, 1))  // Friday
        assertEquals(6, isoDayOfWeek(2022, 1, 1))  // Saturday
        assertEquals(7, isoDayOfWeek(2023, 1, 1))  // Sunday
        assertEquals(1, isoDayOfWeek(2024, 1, 1))  // Monday
        assertEquals(3, isoDayOfWeek(2026, 10, 28))  // Wednesday
    }

    @Test
    fun epochDays() {
        assertEquals(0L, daysSinceEpoch(1970, 1, 1))
        assertEquals(-1L, daysSinceEpoch(1969, 12, 31))
        assertEquals(20_454L, daysSinceEpoch(2026, 1, 1))
    }

    @Test
    fun generatedWeekBucketsAreContiguousAcrossNewYear() {
        // 20 weekly buckets ending in the week of 2027-01-06 span 2026, a 53-week year.
        val keys = (19 downTo 0).map { bucketKeyAndLabel(DateParts(2027, 1, 6), BucketPeriod.WEEK, it).first }
        assertEquals(keys.distinct(), keys)
        assertEquals("2026-W35", keys.first())
        assertEquals("2026-W53", keys[keys.size - 2])
        assertEquals("2027-W01", keys.last())
    }

    @Test
    fun lateDecemberTradesLandInAGeneratedBucket() {
        // The old calendar-year key for Dec 30-31 2024 was 2024-W01, which was never generated.
        val generated = (0 until 3).map { bucketKeyAndLabel(DateParts(2025, 1, 2), BucketPeriod.WEEK, it) }
        assertEquals("2025-W01" to "W01", generated[0])
        assertEquals("2024-W52" to "W52", generated[1])
        val keys = generated.map { it.first }.toSet()
        for (date in listOf("2024-12-29", "2024-12-30", "2024-12-31", "2025-01-01")) {
            assertTrue(bucketKeyForDate("$date 23:00:00", BucketPeriod.WEEK) in keys, date)
        }
    }

    private fun closedAt(closeDate: String, profit: Double, botId: Long = 1) = Trade(
        botId = botId, tradeId = 1, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
        openDate = closeDate, closeDate = closeDate, openRate = 1.0, closeRate = 1.0,
        profitAbs = profit, profitRatio = profit / 100.0, isOpen = false, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    @Test
    fun utcToday() {
        assertEquals(DateParts(1970, 1, 1), utcDateParts(0L))
        assertEquals(DateParts(1969, 12, 31), utcDateParts(-1L))
        // The test bot's open_timestamp for "2026-12-01 18:59:48".
        assertEquals(DateParts(2026, 12, 1), utcDateParts(1_796_151_588_865L))
        assertEquals(DateParts(2028, 2, 29), utcDateParts(1_835_481_599_000L)) // 23:59:59 UTC
    }

    @Test
    fun aTradeClosingLateInTheUtcDayIsToday() {
        // Closed at 23:30 UTC on Dec 3: in New York it is still Dec 3, in Zurich already Dec 4.
        // The buckets are UTC days, as FreqTrade's /daily, so it counts on Dec 3 wherever the phone is.
        val buckets = buildProfitBuckets(
            listOf(closedAt("2026-12-03 23:30:00", 5.0), closedAt("2026-12-03 00:10:00", 1.0)),
            BucketPeriod.DAY, bucketCount = 2, today = DateParts(2026, 12, 3)
        )
        assertEquals(listOf("12/02" to 0.0, "12/03" to 6.0), buckets.map { it.label to it.profitAbs })
    }

    @Test
    fun percentIsOverTheBalanceAtThePeriodsStartAsFreqTrade() {
        // FreqTrade's /daily: balance now 1,010; today +10 on 1,000; yesterday -20 on 1,020.
        val trades = listOf(
            closedAt("2026-12-03 10:00:00", 4.0), closedAt("2026-12-03 12:00:00", 6.0),
            closedAt("2026-12-02 09:00:00", -20.0)
        )
        val buckets = buildProfitBuckets(
            trades, BucketPeriod.DAY, bucketCount = 3, today = DateParts(2026, 12, 3),
            totalStakes = mapOf(1L to 1010.0)
        )
        assertEquals(listOf(0.0, -20.0 / 1020.0 * 100, 1.0), buckets.map { it.profitPct!! })
        // Without the balance there's no percentage.
        assertEquals(null, buildProfitBuckets(trades, BucketPeriod.DAY, 3, DateParts(2026, 12, 3)).last().profitPct)
    }

    @Test
    fun severalBotsAddUpProfitsAndBalances() {
        val trades = listOf(closedAt("2026-12-03 10:00:00", 10.0, botId = 1), closedAt("2026-12-03 11:00:00", 5.0, botId = 2))
        val today = buildProfitBuckets(
            trades, BucketPeriod.DAY, bucketCount = 1, today = DateParts(2026, 12, 3),
            totalStakes = mapOf(1L to 1010.0, 2L to 505.0, 3L to 500.0)
        ).single()
        // 15 on 1,000 + 500 + 500 (the third bot had no trade but counts).
        assertEquals(15.0 / 2000.0 * 100, today.profitPct!!, 1e-9)
    }
}
