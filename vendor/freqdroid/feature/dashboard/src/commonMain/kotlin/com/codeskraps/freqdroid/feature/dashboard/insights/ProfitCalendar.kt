package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.DateParts
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import com.codeskraps.freqdroid.feature.common.util.utcDateParts
import com.codeskraps.freqdroid.feature.common.util.weekdayOf
import com.codeskraps.freqdroid.feature.common.util.daysInMonth
import kotlin.math.abs

/** A calendar month; [next] and [previous] step through them. */
internal data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    val next: YearMonth get() = if (month == 12) YearMonth(year + 1, 1) else YearMonth(year, month + 1)
    val previous: YearMonth get() = if (month == 1) YearMonth(year - 1, 12) else YearMonth(year, month - 1)
    override fun compareTo(other: YearMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })
}

internal val DateParts.yearMonth: YearMonth get() = YearMonth(year, month)

/** One day's closed trades, newest first. */
internal data class CalendarDay(val day: Int, val trades: List<Trade>) {
    val profit: Double = trades.sumOf { it.profitAbs }
    /** [profit] on the stake those trades put in, in percent; 0 with none. */
    val profitPct: Double = trades.sumOf { it.stakeAmount }.let { stake -> if (stake > 0.0) profit / stake * 100.0 else 0.0 }
}

/** A month of the profit calendar: every day of it, in order, and [leadingBlanks] before a Monday-first grid's 1st. */
internal data class CalendarMonth(val month: YearMonth, val leadingBlanks: Int, val days: List<CalendarDay>) {
    private val traded: List<CalendarDay> = days.filter { it.trades.isNotEmpty() }
    val profit: Double = traded.sumOf { it.profit }
    val tradeCount: Int = traded.sumOf { it.trades.size }
    val greenDays: Int = traded.count { it.profit > 0.0 }
    val redDays: Int = traded.count { it.profit < 0.0 }
    private val largest: Double = traded.maxOfOrNull { abs(it.profit) } ?: 0.0

    /** How strong [day]'s colour is, 0 to 1: its profit or loss against the month's largest. */
    fun strength(day: CalendarDay): Float = if (largest > 0.0) (abs(day.profit) / largest).toFloat() else 0f
}

/** The closed trades by the UTC day they closed, as FreqTrade's `/daily` and Stats → Profit count them. */
internal fun tradesByDay(closed: List<Trade>): Map<DateParts, List<Trade>> = closed
    .mapNotNull { t -> t.closeDate?.let(::parseDateToEpochMs)?.let { it to t } }
    .sortedByDescending { it.first }
    .groupBy({ utcDateParts(it.first) }, { it.second })

internal fun calendarMonth(byDay: Map<DateParts, List<Trade>>, month: YearMonth): CalendarMonth = CalendarMonth(
    month = month,
    leadingBlanks = weekdayOf(DateParts(month.year, month.month, 1)),
    days = (1..daysInMonth(month.year, month.month)).map { d ->
        CalendarDay(d, byDay[DateParts(month.year, month.month, d)].orEmpty())
    }
)
