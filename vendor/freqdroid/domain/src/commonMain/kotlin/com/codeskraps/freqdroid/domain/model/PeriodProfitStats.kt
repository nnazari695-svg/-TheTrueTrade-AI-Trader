package com.codeskraps.freqdroid.domain.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

private const val DAY_MS = 86_400_000L

/** FreqTrade's value for a ratio whose spread is 0 or undefined: "not optimal". */
private const val NOT_OPTIMAL = -100.0

/**
 * [info] (the bot's `/profit`) with its profit figures worked out again for [window] from the
 * cached [trades] (open and closed) and their [fills], as FreqTrade's `/profit` would give them
 * for a start date: `_rpc_trade_statistics(start_date=…)` in freqtrade/rpc/rpc.py, with
 * `calculate_expectancy`, `calculate_max_drawdown`, `calculate_sharpe`, `calculate_sortino`,
 * `calculate_sqn`, `calculate_calmar` and `calculate_cagr` from freqtrade/data/metrics.py
 * (FreqTrade 2026.12). The REST API has no start date, so the app does it.
 *
 * - Closed trades count when they closed in the window, open ones only when it runs to now, as
 *   FreqTrade's `close_date >= start_date` with open trades always in. A stretch that ends
 *   earlier also leaves out what closed after it.
 * - Every ratio is over [startingBalance], FreqTrade's starting balance, as FreqTrade does.
 * - CAGR is the one figure not as FreqTrade gives it for a start date: FreqTrade compounds the
 *   whole history's growth (starting balance to today's wallet) over the period's days, which
 *   for a few months reads as hundreds of percent. Here it's `calculate_cagr` from the balance
 *   when the period starts (starting balance plus what closed before) to that plus the period's
 *   closed profit, over FreqTrade's days.
 * - The best pair's return and the trading volume come from [fills]; a trade without cached
 *   fills counts its stake as its cost.
 *
 * The long and short breakdowns ([BotGeneralInfo.longInfo], [BotGeneralInfo.shortInfo]) are
 * worked out the same way when the bot sends them.
 *
 * [span] is the days the yearly ratios are over (epoch ms); null for a bot's, from its first trade
 * to its last. A backtest counts all of its own, traded or not.
 */
fun periodProfitStats(
    info: BotGeneralInfo,
    window: PeriodWindow,
    trades: List<Trade>,
    fills: List<Fill>,
    startingBalance: Double,
    span: LongRange? = null
): BotGeneralInfo {
    fun forDirection(base: BotGeneralInfo, direction: TradeDirection): BotGeneralInfo {
        fun matches(isShort: Boolean) = when (direction) {
            TradeDirection.ALL -> true
            TradeDirection.LONG -> !isShort
            TradeDirection.SHORT -> isShort
        }
        return statistics(
            base,
            window,
            trades.filter { matches(it.isShort) },
            fills.filter { matches(it.isShort) },
            startingBalance,
            span
        )
    }
    return forDirection(info, TradeDirection.ALL).copy(
        longInfo = info.longInfo?.let { forDirection(it, TradeDirection.LONG) },
        shortInfo = info.shortInfo?.let { forDirection(it, TradeDirection.SHORT) }
    )
}

private class Closed(val trade: Trade, val openMs: Long, val closeMs: Long)

private fun statistics(
    base: BotGeneralInfo,
    window: PeriodWindow,
    all: List<Trade>,
    fills: List<Fill>,
    startingBalance: Double,
    span: LongRange?
): BotGeneralInfo {
    // `order_by(Trade.id)`: the open trades in, while the period runs to now.
    val trades = all.filter { window.includes(it) }.sortedBy { it.tradeId }
    val closed = trades.filter { !it.isOpen }.mapNotNull { t ->
        val close = t.closeDate?.let { tradeTimeMs(it) } ?: return@mapNotNull null
        Closed(t, tradeTimeMs(t.openDate) ?: close, close)
    }

    // _collect_trade_statistics_data
    val durations = closed.map { (it.closeMs - it.openMs) / 1000.0 }
    val closedAbs = closed.map { it.trade.profitAbs }
    val closedRatio = closed.map { it.trade.profitRatio }
    val (won, lost) = closed.partition { it.trade.profitRatio >= 0.0 }
    val winningProfit = won.sumOf { it.trade.profitAbs }
    val losingProfit = lost.sumOf { it.trade.profitAbs }
    // Open trades without a filled entry are skipped, as FreqTrade does.
    val open = trades.filter { it.isOpen && !it.isPendingEntry }
    val allAbs = closedAbs + open.map { it.totalProfitAbs ?: it.profitAbs }
    val allRatio = closedRatio + open.map { it.profitRatio }

    val profitClosedCoin = closedAbs.sum()
    val profitAllCoin = allAbs.sum()

    // `trades_df`: the closed trades, by close date where it matters.
    val byClose = closed.sortedBy { it.closeMs }
    val drawdown = maxDrawdown(byClose, startingBalance)
    val firstMs = span?.first ?: trades.firstOrNull()?.let { tradeTimeMs(it.openDate) }
    val lastMs = span?.last ?: trades.lastOrNull()?.let { tradeTimeMs(it.openDate) }
    val returns = if (startingBalance > 0.0) closedAbs.map { it / startingBalance } else emptyList()

    // CAGR from the balance when the period starts (see periodProfitStats).
    val before = all.filter { !it.isOpen }.sumOf { t ->
        val close = t.closeDate?.let { tradeTimeMs(it) } ?: return@sumOf 0.0
        if (close < window.fromMs) t.profitAbs else 0.0
    }
    val periodStart = startingBalance + before
    val daysPassed = if (firstMs != null && lastMs != null) maxOf(1L, (lastMs - firstMs).floorDiv(DAY_MS)) else 1L

    val best = bestPair(closed.filter { it.closeMs > window.fromMs }, fills)
    val volume = fills.filter { f -> f.orderTimestamp?.let { it in window } == true }
        .sumOf { it.amount * it.safePrice }
    val (expectancy, expectancyRatio) = expectancy(closedAbs)

    return base.copy(
        profitClosedCoin = profitClosedCoin,
        profitClosedRatioMean = if (closedRatio.isEmpty()) 0.0 else closedRatio.average(),
        profitClosedRatio = if (startingBalance > 0.0) profitClosedCoin / startingBalance else 0.0,
        profitAllCoin = profitAllCoin,
        profitAllRatioMean = if (allRatio.isEmpty()) 0.0 else allRatio.average(),
        profitAllRatioSum = allRatio.sum(),
        profitAllRatio = if (startingBalance > 0.0) profitAllCoin / startingBalance else 0.0,
        tradeCount = trades.size,
        closedTradeCount = trades.count { !it.isOpen },
        winningTrades = won.size,
        losingTrades = lost.size,
        avgDuration = pythonTimedelta(if (durations.isEmpty()) 0.0 else durations.sum() / durations.size),
        // FreqTrade sends infinity with no loss, which arrives as null: 0 in the app.
        profitFactor = if (losingProfit != 0.0) winningProfit / abs(losingProfit) else 0.0,
        winrate = if (closed.isNotEmpty()) won.size.toDouble() / closed.size else 0.0,
        expectancy = expectancy,
        expectancyRatio = expectancyRatio,
        tradingVolume = volume,
        bestPair = best?.pair.orEmpty(),
        bestPairProfit = (best?.ratio ?: 0.0) * 100.0,
        bestPairProfitAbs = best?.profitAbs ?: 0.0,
        cagr = cagr(daysPassed, periodStart, periodStart + profitClosedCoin),
        calmar = calmar(returns, firstMs, lastMs, drawdown?.relative),
        sharpe = sharpe(returns, firstMs, lastMs),
        sortino = sortino(returns, firstMs, lastMs),
        sqn = sqn(returns),
        maxDrawdownAbs = drawdown?.abs ?: 0.0,
        maxDrawdownPct = (drawdown?.relative ?: 0.0) * 100.0,
        maxDrawdownStart = drawdown?.highDate.orEmpty(),
        maxDrawdownEnd = drawdown?.lowDate.orEmpty(),
        currentDrawdownAbs = drawdown?.currentAbs ?: 0.0,
        currentDrawdownPct = (drawdown?.currentRelative ?: 0.0) * 100.0,
        currentDrawdownStart = drawdown?.currentHighDate.orEmpty(),
        firstTradeDate = trades.firstOrNull()?.openDate?.let(::printDate).orEmpty(),
        latestTradeDate = trades.lastOrNull()?.openDate?.let(::printDate).orEmpty()
    )
}

private class Drawdown(
    val abs: Double,
    val relative: Double,
    val highDate: String,
    val lowDate: String,
    val currentAbs: Double,
    val currentRelative: Double,
    val currentHighDate: String
)

/**
 * `calculate_max_drawdown` (absolute mode) over the closed trades by close date: the running total
 * against its running high (from 0), with FreqTrade's zero row first. The largest drop is the
 * first lowest point, its high the first highest before it; the current one is the last row's.
 * Null without a closed trade (FreqTrade's empty DrawDownResult).
 */
private fun maxDrawdown(byClose: List<Closed>, startingBalance: Double): Drawdown? {
    if (byClose.isEmpty()) return null
    val n = byClose.size + 1
    val cumulative = DoubleArray(n)
    val high = DoubleArray(n)
    val drop = DoubleArray(n)
    val relative = DoubleArray(n)
    var running = 0.0
    var peak = 0.0
    for (i in 1 until n) {
        running += byClose[i - 1].trade.profitAbs
        peak = maxOf(peak, running)
        cumulative[i] = running
        high[i] = peak
        drop[i] = running - peak
        val rel = if (startingBalance != 0.0) (peak - running) / (startingBalance + peak) else (peak - running) / peak
        relative[i] = if (rel.isNaN()) 0.0 else rel
    }
    fun dateAt(row: Int) = printDate(byClose[maxOf(row - 1, 0)].trade.closeDate.orEmpty())
    fun firstMaxIndex(values: DoubleArray, until: Int): Int {
        var best = 0
        for (i in 1 until until) if (values[i] > values[best]) best = i
        return best
    }
    var lowIdx = 0
    for (i in 1 until n) if (drop[i] < drop[lowIdx]) lowIdx = i
    val highIdx = firstMaxIndex(high, lowIdx + 1)
    val currentHighIdx = firstMaxIndex(high, n - 1)
    return Drawdown(
        abs = abs(drop[lowIdx]),
        relative = relative[lowIdx],
        highDate = dateAt(highIdx),
        lowDate = dateAt(lowIdx),
        currentAbs = high[n - 1] - cumulative[n - 1],
        currentRelative = relative[n - 1],
        currentHighDate = dateAt(currentHighIdx)
    )
}

/** `calculate_expectancy`: winners and losers by profit_abs above or below 0 (a 0 is neither). */
private fun expectancy(profits: List<Double>): Pair<Double, Double> {
    if (profits.isEmpty()) return 0.0 to 100.0
    val wins = profits.filter { it > 0.0 }
    val losses = profits.filter { it < 0.0 }
    val averageWin = if (wins.isNotEmpty()) wins.sum() / wins.size else 0.0
    val averageLoss = if (losses.isNotEmpty()) abs(losses.sum()) / losses.size else 0.0
    val winrate = wins.size.toDouble() / profits.size
    val loserate = losses.size.toDouble() / profits.size
    val expectancy = winrate * averageWin - loserate * averageLoss
    val ratio = if (averageLoss > 0.0) (1 + averageWin / averageLoss) * winrate - 1 else 100.0
    return expectancy to ratio
}

/** Python's `timedelta.days` between the first and last trade's open: whole days, rounded down, at least 1. */
private fun daysPeriod(firstMs: Long, lastMs: Long): Long = maxOf(1L, (lastMs - firstMs).floorDiv(DAY_MS))

private fun sharpe(returns: List<Double>, firstMs: Long?, lastMs: Long?): Double {
    if (returns.isEmpty() || firstMs == null || lastMs == null || firstMs == lastMs) return 0.0
    return annualised(returns.sum() / daysPeriod(firstMs, lastMs), populationStdDev(returns))
}

private fun sortino(returns: List<Double>, firstMs: Long?, lastMs: Long?): Double {
    if (returns.isEmpty() || firstMs == null || lastMs == null || firstMs == lastMs) return 0.0
    return annualised(returns.sum() / daysPeriod(firstMs, lastMs), populationStdDev(returns.filter { it < 0.0 }))
}

/** `calculate_sqn`: the sample (ddof 1) deviation, rounded to 4 places. */
private fun sqn(returns: List<Double>): Double {
    if (returns.isEmpty()) return 0.0
    val deviation = sampleStdDev(returns)
    val sqn = if (deviation != 0.0 && !deviation.isNaN()) sqrt(returns.size.toDouble()) * (returns.average() / deviation) else NOT_OPTIMAL
    return round(sqn * 10_000.0) / 10_000.0
}

private fun calmar(returns: List<Double>, firstMs: Long?, lastMs: Long?, maxDrawdown: Double?): Double {
    if (returns.isEmpty() || firstMs == null || lastMs == null || firstMs == lastMs) return 0.0
    return calmarRatio(returns.sum(), firstMs, lastMs, maxDrawdown ?: return 0.0)
}

/**
 * `calculate_calmar` as FreqTrade 2026.12 corrected it: the closed [profitRatio] (over the starting
 * balance) scaled to a year, over the worst drawdown (0 to 1). Before, FreqTrade's was 5.2 times that
 * (`* 100 * sqrt(365)` for `* 365`), so a Calmar it sent can't be compared without knowing which it is.
 */
fun calmarRatio(profitRatio: Double, firstMs: Long, lastMs: Long, maxDrawdown: Double): Double =
    if (maxDrawdown != 0.0 && !maxDrawdown.isNaN()) profitRatio / daysPeriod(firstMs, lastMs) * 365.0 / maxDrawdown else NOT_OPTIMAL

/** `calculate_cagr`; 0 when it can't be said or doesn't fit a number. */
private fun cagr(daysPassed: Long, startingBalance: Double, finalBalance: Double): Double {
    if (finalBalance < 0.0 || startingBalance <= 0.0 || daysPassed <= 0) return 0.0
    val value = (finalBalance / startingBalance).pow(1.0 / (daysPassed / 365.0)) - 1.0
    return if (value.isFinite()) value else 0.0
}

private class BestPair(val pair: String, val profitAbs: Double, val ratio: Double?)

/**
 * `Trade.get_best_pair`: the pair with the most profit in coin, and that profit over what its
 * trades' entries cost (each entry fill's amount × price over the leverage).
 */
private fun bestPair(closed: List<Closed>, fills: List<Fill>): BestPair? {
    if (closed.isEmpty()) return null
    val cost = EntryCosts(fills)
    return closed.groupBy { it.trade.pair }.map { (pair, of) ->
        val paid = of.sumOf { cost.of(it.trade) }
        val profit = of.sumOf { it.trade.profitAbs }
        BestPair(pair, profit, if (paid != 0.0) profit / paid else null)
    }.maxByOrNull { it.profitAbs }
}

/**
 * What a trade's entries cost, as `_generic_performance_query`'s `cost_per_pair` counts it: each
 * filled entry order's amount × price over the trade's leverage. A trade without cached fills
 * counts its stake.
 */
private class EntryCosts(fills: List<Fill>) {
    private val entries = fills.filter { it.isEntry && it.amount > 0.0 }.groupBy { it.botId to it.tradeId }

    fun of(trade: Trade): Double {
        val leverage = trade.leverage?.takeIf { it > 0.0 } ?: 1.0
        return entries[trade.botId to trade.tradeId]?.sumOf { it.amount * it.safePrice / leverage } ?: trade.stakeAmount
    }
}

/**
 * FreqTrade's `/performance`, `/entries`, `/exits` and `/mix_tags` rows (`_generic_performance_query`)
 * over [closed] trades, grouped by [label]: the profit in coin, its share of what the group's
 * entries cost (in percent) and the count, the most profit first.
 */
fun performanceRows(closed: List<Trade>, fills: List<Fill>, label: (Trade) -> String): List<StatsRow> {
    val cost = EntryCosts(fills)
    return closed.filter { !it.isOpen }.groupBy(label).map { (name, of) ->
        val paid = of.sumOf { cost.of(it) }
        val profit = of.sumOf { it.profitAbs }
        StatsRow(label = name, profitPct = if (paid != 0.0) profit / paid * 100.0 else 0.0, profitAbs = profit, count = of.size)
    }.sortedByDescending { it.profitAbs }
}

/**
 * A Performance row's figures as FreqTrade's backtest report has them (`_generate_result_line` in
 * freqtrade/optimize/optimize_reports): of the row's trades alone, over the run's starting balance
 * and days. Null where FreqTrade writes a stand-in (-100, or 0 for a profit factor): there's no
 * spread, loss or drawdown to divide by.
 */
data class RowFigures(
    /** A win is a profit above 0. */
    val winRate: Double,
    val profitFactor: Double?,
    val expectancyRatio: Double?,
    val sharpe: Double?,
    val sortino: Double?,
    val calmar: Double?,
    val cagr: Double,
    val sqn: Double?,
    val pValue: Double,
    /** Of the balance at its high, as a ratio. */
    val maxDrawdown: Double,
    val avgHeldMs: Long
)

/**
 * The [RowFigures] of a run's [trades] by [label], as [performanceRows] groups them.
 *
 * @param span the run's days, or the part of them in [window].
 * @param window only the trades that closed in it; CAGR then starts from the balance it began with, as in [periodProfitStats].
 */
fun rowFigures(
    trades: List<Trade>, startingBalance: Double, span: LongRange, window: PeriodWindow? = null, label: (Trade) -> String
): Map<String, RowFigures> {
    val closed = trades.filter { !it.isOpen }.mapNotNull { t ->
        val close = t.closeDate?.let { tradeTimeMs(it) } ?: return@mapNotNull null
        Closed(t, tradeTimeMs(t.openDate) ?: close, close)
    }.sortedBy { it.closeMs }
    val beganWith = startingBalance + if (window == null) 0.0 else closed.filter { it.closeMs < window.fromMs }.sumOf { it.trade.profitAbs }
    val days = daysPeriod(span.first, span.last)
    return closed.filter { window == null || it.closeMs in window }.groupBy { label(it.trade) }.mapValues { (_, of) ->
        val profits = of.map { it.trade.profitAbs }
        val returns = if (startingBalance > 0.0) profits.map { it / startingBalance } else emptyList()
        val lost = -profits.filter { it < 0.0 }.sum()
        val drawdown = maxDrawdown(of, startingBalance)
        RowFigures(
            winRate = profits.count { it > 0.0 }.toDouble() / of.size,
            profitFactor = if (lost > 0.0) profits.filter { it > 0.0 }.sum() / lost else null,
            expectancyRatio = expectancy(profits).second.takeIf { lost > 0.0 },
            sharpe = sharpe(returns, span.first, span.last).orNull(),
            sortino = sortino(returns, span.first, span.last).orNull(),
            calmar = calmar(returns, span.first, span.last, drawdown?.relative).orNull(),
            cagr = cagr(days, beganWith, beganWith + profits.sum()),
            sqn = sqn(returns).orNull(),
            pValue = pValue(returns),
            maxDrawdown = drawdown?.relative ?: 0.0,
            avgHeldMs = of.sumOf { it.closeMs - it.openMs } / of.size
        )
    }
}

private fun Double.orNull(): Double? = takeIf { it != NOT_OPTIMAL }

/** `calculate_p_value`: how likely a mean this far from 0 is by chance (two-sided t-test); 1 when it can't be said. */
private fun pValue(returns: List<Double>): Double {
    val deviation = sampleStdDev(returns)
    if (returns.size < 2 || deviation == 0.0) return 1.0
    val t = returns.average() / (deviation / sqrt(returns.size.toDouble()))
    val freedom = returns.size - 1.0
    return incompleteBeta(freedom / 2.0, 0.5, freedom / (freedom + t * t))
}

/** The regularised incomplete beta function, by its continued fraction (Lentz's method). */
private fun incompleteBeta(a: Double, b: Double, x: Double): Double {
    if (x <= 0.0) return 0.0
    if (x >= 1.0) return 1.0
    // Where the fraction converges fast; the other side is its mirror.
    if (x > (a + 1.0) / (a + b + 2.0)) return 1.0 - incompleteBeta(b, a, 1.0 - x)
    fun safe(value: Double) = if (abs(value) < 1e-300) 1e-300 else value
    var c = 1.0
    var d = 1.0 / safe(1.0 - (a + b) * x / (a + 1.0))
    var fraction = d
    for (m in 1..500) {
        val even = m * (b - m) * x / ((a + 2 * m - 1) * (a + 2 * m))
        d = 1.0 / safe(1.0 + even * d)
        c = safe(1.0 + even / c)
        fraction *= d * c
        val odd = -(a + m) * (a + b + m) * x / ((a + 2 * m) * (a + 2 * m + 1))
        d = 1.0 / safe(1.0 + odd * d)
        c = safe(1.0 + odd / c)
        fraction *= d * c
        if (abs(d * c - 1.0) < 1e-14) break
    }
    return exp(lnGamma(a + b) - lnGamma(a) - lnGamma(b) + a * ln(x) + b * ln(1.0 - x)) * fraction / a
}

/** The logarithm of the gamma function above 0, by Stirling's series. */
private fun lnGamma(value: Double): Double {
    var x = value
    var shift = 0.0
    while (x < 10.0) {
        shift -= ln(x)
        x += 1.0
    }
    val square = 1.0 / (x * x)
    val series = (1.0 / 12 - square * (1.0 / 360 - square * (1.0 / 1260 - square * (1.0 / 1680 - square / 1188)))) / x
    return shift + (x - 0.5) * ln(x) - x + 0.5 * ln(2 * PI) + series
}

/** numpy's `np.std` (ddof 0); NaN for no values, as numpy gives. */
private fun populationStdDev(values: List<Double>): Double {
    if (values.isEmpty()) return Double.NaN
    val mean = values.average()
    return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
}

/** pandas' `Series.std()` (ddof 1); NaN for fewer than two values. */
private fun sampleStdDev(values: List<Double>): Double {
    if (values.size < 2) return Double.NaN
    val mean = values.average()
    return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
}

/** FreqTrade's `_calculate_annualized_ratio` with daily returns. */
private fun annualised(mean: Double, denominator: Double): Double =
    if (denominator != 0.0 && !denominator.isNaN()) mean / denominator * sqrt(365.0) else NOT_OPTIMAL

/** FreqTrade's `format_date`: "yyyy-MM-dd HH:mm:ss". */
private fun printDate(date: String): String = date.take(19).replace('T', ' ')

/** Python's `str(timedelta(seconds=…))` without the fraction: "2:03:04", "1 day, 2:03:04". */
internal fun pythonTimedelta(seconds: Double): String {
    val total = floor(seconds).toLong()
    val days = total / 86_400
    val rest = total % 86_400
    val time = "${rest / 3600}:${(rest % 3600 / 60).toString().padStart(2, '0')}:${(rest % 60).toString().padStart(2, '0')}"
    return when (days) {
        0L -> time
        1L -> "1 day, $time"
        else -> "$days days, $time"
    }
}
