package com.codeskraps.freqdroid.domain.model

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val DAY_MS = 86_400_000L

/**
 * The stretch Stats shows (the period chip at the end of its tab row): everything, the last few
 * months up to now, or a stretch picked on the range selector. Saved as [encode] gives it.
 */
sealed interface StatsPeriod {

    /** Every trade: the bot's own `/profit` figures. */
    data object All : StatsPeriod

    /** The last [preset]'s days up to now, rolling on with the clock, or up to [endMs]: a backtest's end. */
    data class Last(val preset: Preset, val endMs: Long? = null) : StatsPeriod

    /** From [fromMs] to [toMs], or to now (open trades included) when [toMs] is null. */
    data class Between(val fromMs: Long, val toMs: Long?) : StatsPeriod

    /**
     * Days back from now, as FreqTrade's Telegram `/profit <days>` counts them; year to date from
     * 1 January (UTC) instead.
     */
    enum class Preset(val label: String, val days: Int) {
        MONTH("1M", 30), THREE_MONTHS("3M", 90), SIX_MONTHS("6M", 182), YEAR_TO_DATE("YTD", 0), YEAR("1Y", 365);

        /** Where it starts at [nowMs]. */
        fun fromMs(nowMs: Long): Long =
            if (this == YEAR_TO_DATE) yearStartMs(nowMs) else nowMs - days * DAY_MS
    }

    /** What's in it at [nowMs]; null for [All]. */
    fun window(nowMs: Long): PeriodWindow? = when (this) {
        All -> null
        is Last -> when {
            endMs == null -> PeriodWindow(preset.fromMs(nowMs), null)
            // Most backtests end at a midnight: on 1 January, the year to date is the one that just ended.
            preset == Preset.YEAR_TO_DATE -> PeriodWindow(preset.fromMs(endMs - 1), endMs)
            else -> PeriodWindow(preset.fromMs(endMs), endMs)
        }
        is Between -> PeriodWindow(fromMs, toMs)
    }

    /**
     * What it's compared with at [nowMs] (Stats' "Compare with the period before"): as long a
     * stretch just before it, or for YTD the same dates last year. Null for [All], which has
     * nothing before it. It never runs to now, so open trades are never in it.
     */
    fun previousWindow(nowMs: Long): PeriodWindow? {
        val window = window(nowMs) ?: return null
        if (this is Last && preset == Preset.YEAR_TO_DATE) {
            val lastYear = yearStartMs(window.fromMs - 1)
            return PeriodWindow(lastYear, lastYear + ((endMs ?: nowMs) - window.fromMs))
        }
        val span = (window.toMs?.plus(1) ?: nowMs) - window.fromMs
        return PeriodWindow(window.fromMs - span, window.fromMs - 1)
    }

    fun encode(): String = when (this) {
        All -> "all"
        is Last -> "last:${preset.name}" + endMs?.let { ":$it" }.orEmpty()
        is Between -> "between:$fromMs:${toMs ?: "now"}"
    }

    companion object {
        /** [encode]'s text back; [All] for anything else. */
        fun decode(text: String): StatsPeriod {
            val parts = text.split(':')
            return when (parts.firstOrNull()) {
                "last" -> Preset.entries.firstOrNull { it.name == parts.getOrNull(1) }?.let { Last(it, parts.getOrNull(2)?.toLongOrNull()) } ?: All
                "between" -> {
                    val from = parts.getOrNull(1)?.toLongOrNull() ?: return All
                    val to = parts.getOrNull(2)
                    if (to == "now") Between(from, null) else to?.toLongOrNull()?.let { Between(from, it) } ?: All
                }
                else -> All
            }
        }
    }
}

/**
 * A period's bounds in epoch ms: closed trades count when they closed in [fromMs]..[toMs], as
 * FreqTrade's `close_date >= start_date`; open trades only when it runs to now ([toMs] null).
 */
data class PeriodWindow(val fromMs: Long, val toMs: Long?) {
    val toNow: Boolean get() = toMs == null

    operator fun contains(ms: Long): Boolean = ms >= fromMs && (toMs == null || ms <= toMs)

    /** Whether [trade] counts: closed in the window, or open while it runs to now. */
    fun includes(trade: Trade): Boolean =
        if (trade.isOpen) toNow
        else trade.closeDate?.let { tradeTimeMs(it) }?.let { it in this } == true
}

/** The trades [period] keeps at [nowMs]; all of them for [StatsPeriod.All]. */
fun List<Trade>.inPeriod(period: StatsPeriod, nowMs: Long): List<Trade> {
    val window = period.window(nowMs) ?: return this
    return filter { window.includes(it) }
}

/** A bot's "yyyy-MM-dd HH:mm:ss" (or ISO) time, UTC, in epoch ms; null when it can't be read. */
@OptIn(ExperimentalTime::class)
fun tradeTimeMs(date: String): Long? {
    val s = date.take(19).replace(' ', 'T')
    if (s.length < 19) return null
    return runCatching { Instant.parse("${s}Z").toEpochMilliseconds() }.getOrNull()
}

/** 1 January 00:00 UTC of [nowMs]'s year. */
@OptIn(ExperimentalTime::class)
private fun yearStartMs(nowMs: Long): Long {
    val year = Instant.fromEpochMilliseconds(nowMs).toString().takeWhile { it != '-' }
    return Instant.parse("$year-01-01T00:00:00Z").toEpochMilliseconds()
}
