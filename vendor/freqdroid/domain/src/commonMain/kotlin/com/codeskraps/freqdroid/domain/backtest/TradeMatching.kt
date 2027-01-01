package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import kotlin.math.abs

/** A backtest's trade ([run]) and the bot's real one, when they are the same; else the only one there is. */
data class MatchedTrade(val openedMs: Long, val run: Trade?, val bot: Trade?) {
    /** Any of the two. */
    val trade: Trade get() = bot ?: run!!

    /** The backtest still held it at its last candle, where FreqTrade closes everything. */
    val runEndedFirst: Boolean get() = run != null && (run.isOpen || run.exitReason == FORCE_EXIT)

    /** Both came to their own end, so how they ended can be compared. */
    val bothEnded: Boolean get() = run != null && bot != null && !bot.isOpen && !runEndedFirst

    /** [bothEnded], for different reasons. A stop that the exchange kept is any of the backtest's stops. */
    val otherReason: Boolean
        get() = bothEnded && run?.exitReason != bot?.exitReason && !(bot?.exitReason == EXCHANGE_STOP && run?.exitReason in STOPS)

    private companion object {
        const val FORCE_EXIT = "force_exit"
        const val EXCHANGE_STOP = "stoploss_on_exchange"
        val STOPS = setOf("stop_loss", "trailing_stop_loss")
    }
}

/**
 * What a backtest and a bot both traded and what only one of them did, over [days], the ones both cover.
 *
 * @property trades newest first.
 */
class TradeMatch(val days: PeriodWindow, val trades: List<MatchedTrade>) {
    val both: List<MatchedTrade> = trades.filter { it.run != null && it.bot != null }
    val onlyBot: List<MatchedTrade> = trades.filter { it.run == null }
    val onlyRun: List<MatchedTrade> = trades.filter { it.bot == null }

    private val ended = both.filter { it.bothEnded }
    val endedCount: Int = ended.size
    val otherReasons: Int = ended.count { it.otherReason }

    /** The mean profit of the ones that ended in both, as a ratio; null without any. */
    val runProfit: Double? = ended.takeIf { it.isNotEmpty() }?.map { it.run!!.profitRatio }?.average()
    val botProfit: Double? = ended.takeIf { it.isNotEmpty() }?.map { it.bot!!.profitRatio }?.average()
}

/**
 * [run]'s trades beside [bot]'s: the same pair and direction, opened within about a candle of each other. A backtest
 * opens on the candle's first second; a bot some seconds later, or a candle later when it was busy. Null when they
 * have no time in common.
 */
fun matchTrades(run: Compared, bot: Compared): TradeMatch? {
    val from = maxOf(run.fromMs, bot.fromMs)
    val to = minOf(run.toMs, bot.toMs)
    if (to <= from) return null
    val candle = listOfNotNull(timeframeMinutes(run.info.timeframe), timeframeMinutes(bot.info.timeframe)).maxOrNull() ?: UNKNOWN_CANDLE
    val apart = candle * 60_000L * 3 / 2

    fun Compared.byPair() = opened.groupBy { (_, t) -> t.pair to t.isShort }
    val runs = run.byPair()
    val bots = bot.byPair()
    val trades = buildList {
        (runs.keys + bots.keys).forEach { addAll(pairUp(runs[it].orEmpty(), bots[it].orEmpty(), apart)) }
    }
    // One at the edge that has its other half counts; one alone there may only be missing it for the dates.
    val days = PeriodWindow(from, to)
    return TradeMatch(days, trades.filter { m ->
        if (m.run != null && m.bot != null) m.openedMs in from - apart..to + apart else m.openedMs in from..to
    }.sortedByDescending { it.openedMs })
}

/** The closest ones first, so that a trade opened a candle late doesn't take the next one's place. */
private fun pairUp(runs: List<Pair<Long, Trade>>, bots: List<Pair<Long, Trade>>, apart: Long): List<MatchedTrade> {
    class Candidate(val run: Int, val bot: Int, val apart: Long)

    val candidates = mutableListOf<Candidate>()
    var first = 0
    bots.forEachIndexed { b, (at, _) ->
        while (first < runs.size && runs[first].first < at - apart) first++
        var r = first
        while (r < runs.size && runs[r].first <= at + apart) {
            candidates += Candidate(r, b, abs(runs[r].first - at))
            r++
        }
    }
    val botOf = arrayOfNulls<Int>(runs.size)
    val taken = BooleanArray(bots.size)
    candidates.sortedBy { it.apart }.forEach { c ->
        if (botOf[c.run] == null && !taken[c.bot]) {
            botOf[c.run] = c.bot
            taken[c.bot] = true
        }
    }
    return runs.mapIndexed { r, (at, trade) -> MatchedTrade(at, trade, botOf[r]?.let { bots[it].second }) } +
        bots.filterIndexed { b, _ -> !taken[b] }.map { (at, trade) -> MatchedTrade(at, null, trade) }
}

/** In minutes, for a server that doesn't say its timeframe. */
private const val UNKNOWN_CANDLE = 60
