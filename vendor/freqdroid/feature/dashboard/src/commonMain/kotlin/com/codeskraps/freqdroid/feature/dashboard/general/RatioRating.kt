package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs

internal enum class RatioRating(val label: String) { LOSING("Losing"), WEAK("Weak"), FAIR("Fair"), GOOD("Good") }

/**
 * Where a ratio turns from one [RatioRating] to the next. Below [weak] the bot loses money, which is
 * a fact; [fair] and [good] are rules of thumb. [min] and [max] are only the ends of its bar.
 */
internal enum class RatioScale(
    val min: Double, val weak: Double, val fair: Double, val good: Double, val max: Double
) {
    PROFIT_FACTOR(0.0, 1.0, 1.25, 1.75, 3.0),
    CAGR_PCT(-15.0, 0.0, 5.0, 15.0, 40.0),
    SHARPE(-1.0, 0.0, 1.0, 2.0, 4.0),
    SORTINO(-1.0, 0.0, 1.0, 2.0, 4.0),
    CALMAR(-3.0, 0.0, 1.0, 3.0, 6.0),
    SQN(-1.6, 0.0, 1.6, 2.5, 4.0),
    EXPECTANCY_RATIO(-0.25, 0.0, 0.1, 0.25, 0.5);

    fun rate(value: Double): RatioRating = when {
        value < weak -> RatioRating.LOSING
        value < fair -> RatioRating.WEAK
        value < good -> RatioRating.FAIR
        else -> RatioRating.GOOD
    }

    /** [value]'s place on a bar of four equally wide bands, 0 to 1; beyond the ends it stays at them. */
    fun position(value: Double): Float {
        val edges = listOf(min, weak, fair, good, max)
        val band = rate(value).ordinal
        val within = ((value - edges[band]) / (edges[band + 1] - edges[band])).coerceIn(0.0, 1.0)
        return ((band + within) / RatioRating.entries.size).toFloat()
    }
}

private const val MIN_CLOSED_TRADES = 30
private const val MIN_DAYS = 30
private const val DAY_MS = 86_400_000L

/**
 * The bots whose ratios can't be relied on yet: under 30 closed trades or 30 days, they swing wildly.
 * One such bot is enough to throw the average off, so any of them counts. A bot with no
 * closed trade has no ratios and doesn't count; one with no start date goes by its trades.
 */
internal fun tooEarlyToRate(infos: List<BotGeneralInfo>, nowMs: Long = currentTimeMillis()): List<BotGeneralInfo> =
    infos.filter { info ->
        val closed = info.winningTrades + info.losingTrades
        val start = parseDateToEpochMs(info.botStartDate.ifBlank { info.firstTradeDate })
        closed > 0 && (closed < MIN_CLOSED_TRADES || (start != null && nowMs - start < MIN_DAYS * DAY_MS))
    }
