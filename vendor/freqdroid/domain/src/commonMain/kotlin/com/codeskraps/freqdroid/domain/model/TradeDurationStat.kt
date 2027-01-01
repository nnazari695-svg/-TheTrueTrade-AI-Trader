package com.codeskraps.freqdroid.domain.model

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** A closed trade's result, as FreqTrade's `/stats` splits them: by the sign of its profit. */
enum class TradeOutcome { WIN, DRAW, LOSS }

/**
 * How long one bot's closed trades of one direction and [outcome] lasted: [count] trades,
 * [totalSeconds] open in all. FreqTrade's `/stats` gives the averages over all trades; these
 * come from the cached trades instead, so they follow the Long/Short filter.
 */
data class TradeDurationStat(
    val botId: Long,
    val isShort: Boolean,
    val outcome: TradeOutcome,
    val count: Int,
    val totalSeconds: Double
)

/** [trades]' closed ones reduced to [TradeDurationStat]s, as the trade table's `selectDurationStats` does. */
fun durationStatsOf(trades: List<Trade>): List<TradeDurationStat> {
    data class Key(val botId: Long, val isShort: Boolean, val outcome: TradeOutcome)
    val counts = LinkedHashMap<Key, Int>()
    val seconds = LinkedHashMap<Key, Double>()
    trades.forEach { t ->
        if (t.isOpen) return@forEach
        val open = utcSeconds(t.openDate) ?: return@forEach
        val close = t.closeDate?.let(::utcSeconds) ?: return@forEach
        val key = Key(t.botId, t.isShort, outcomeOf(t.profitRatio))
        counts[key] = (counts[key] ?: 0) + 1
        seconds[key] = (seconds[key] ?: 0.0) + (close - open)
    }
    return counts.map { (k, n) -> TradeDurationStat(k.botId, k.isShort, k.outcome, n, seconds.getValue(k)) }
}

/** FreqTrade's `trade_win_loss`: above zero wins, below loses, exactly zero is a draw. */
fun outcomeOf(profitRatio: Double): TradeOutcome = when {
    profitRatio > 0 -> TradeOutcome.WIN
    profitRatio < 0 -> TradeOutcome.LOSS
    else -> TradeOutcome.DRAW
}

/** A FreqTrade date ("yyyy-MM-dd HH:mm:ss", UTC; fractions and offsets ignored) in epoch seconds. */
@OptIn(ExperimentalTime::class)
private fun utcSeconds(date: String): Long? {
    val s = date.trim().take(19).replace(' ', 'T')
    if (s.length < 19) return null
    return runCatching { Instant.parse("${s}Z").epochSeconds }.getOrNull()
}
