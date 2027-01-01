package com.codeskraps.freqdroid.domain.model

/** Runs of wins and losses in a bot's closed trades. */
data class TradeStreaks(
    /** The run the newest trade ends: wins positive, losses negative; 0 with no trades. */
    val current: Int,
    val longestWin: Int,
    val longestLoss: Int,
)

/**
 * Streaks in [closedOldestFirst] (closed trades, oldest close first). A win is a profit ratio of
 * 0 or more, as FreqTrade's `/profit` counts winning trades.
 */
fun tradeStreaks(closedOldestFirst: List<Trade>): TradeStreaks {
    var current = 0
    var longestWin = 0
    var longestLoss = 0
    for (trade in closedOldestFirst) {
        current = if (trade.profitRatio >= 0.0) maxOf(current, 0) + 1 else minOf(current, 0) - 1
        longestWin = maxOf(longestWin, current)
        longestLoss = maxOf(longestLoss, -current)
    }
    return TradeStreaks(current, longestWin, longestLoss)
}

data class TradeFees(
    /** Entry and exit fees of the closed trades, in the stake currency. */
    val fees: Double,
    /** Their closed profit with those fees added back. */
    val beforeFees: Double,
)

/**
 * What the closed trades ([closed]) paid in entry and exit fees, in [stakeCurrency], and their
 * profit before fees (FreqTrade's `profit_abs` has them taken out). A fee in [stakeCurrency]
 * counts as it is; one in the trade's base coin (some spot exchanges take it from what was
 * bought) at that trade's open or close rate. Funding fees aren't counted.
 *
 * Null with no fee reported, or when a fee is in another currency (BNB on Binance) that the
 * trade's rates can't convert: a total without it would be wrong.
 */
fun closedTradeFees(closed: List<Trade>, stakeCurrency: String): TradeFees? {
    var fees = 0.0
    var reported = false
    for (trade in closed) {
        val base = trade.pair.substringBefore('/')
        for ((cost, currency, rate) in listOf(
            Triple(trade.feeOpenCost, trade.feeOpenCurrency, trade.openRate),
            Triple(trade.feeCloseCost, trade.feeCloseCurrency, trade.closeRate),
        )) {
            if (cost == null || cost == 0.0) continue
            reported = true
            fees += when {
                currency == null || currency.equals(stakeCurrency, ignoreCase = true) -> cost
                currency.equals(base, ignoreCase = true) && rate != null -> cost * rate
                else -> return null
            }
        }
    }
    if (!reported) return null
    return TradeFees(fees = fees, beforeFees = closed.sumOf { it.profitAbs } + fees)
}

/**
 * How closed trades' exits compare with the best and worst prices FreqTrade saw while they were
 * open (`max_rate` / `min_rate`). Price moves, in percent of the open rate, without leverage.
 */
data class ExitEfficiency(
    /** Winners' average share of their best move that the exit kept, 0 to 100; null without one. */
    val winnersKeptPct: Double?,
    /** How far winners went against the trade before closing, on average: 0 or below. */
    val winnersDipPct: Double?,
    /** How far losers went the trade's way before turning, on average: 0 or above. */
    val losersRanPct: Double?,
    /** The trades with a price range these are over. */
    val trades: Int,
)

/**
 * How far one closed trade's price went each way while it was open, and where it closed: shares of
 * the open rate, without leverage. Shorts are mirrored: their best price is the lowest.
 */
data class TradeExcursion(
    val trade: Trade,
    /** The best move its way: 0 or above. */
    val favourable: Double,
    /** The worst move against it: 0 or above. */
    val adverse: Double,
    /** The move it closed with; negative against it. */
    val captured: Double,
) {
    /** A win is a profit ratio of 0 or more, as `/profit` counts it. */
    val isWin: Boolean get() = trade.profitRatio >= 0.0
}

/** This closed trade's [TradeExcursion]; null without a close rate or the highest and lowest prices FreqTrade saw. */
fun Trade.excursion(): TradeExcursion? {
    val close = closeRate ?: return null
    val high = maxRate ?: return null
    val low = minRate ?: return null
    val open = openRate.takeIf { it > 0.0 } ?: return null
    // The range can miss the last tick: widen it to the open and close.
    val top = maxOf(high, open, close)
    val bottom = minOf(low, open, close)
    return if (isShort) TradeExcursion(this, (open - bottom) / open, (top - open) / open, (open - close) / open)
    else TradeExcursion(this, (top - open) / open, (open - bottom) / open, (close - open) / open)
}

/**
 * [ExitEfficiency] of [closed]'s trades that have an [excursion]; null when none has. Only winners
 * count for what the exit kept: a loser's share of a tiny best move can be thousands of percent
 * below zero and would swamp the average.
 */
fun exitEfficiency(closed: List<Trade>): ExitEfficiency? {
    val moves = closed.mapNotNull { it.excursion() }
    if (moves.isEmpty()) return null
    val (won, lost) = moves.partition { it.isWin }
    val kept = won.filter { it.favourable > 0.0 }.map { (it.captured / it.favourable).coerceIn(0.0, 1.0) }
    return ExitEfficiency(
        winnersKeptPct = kept.takeIf { it.isNotEmpty() }?.let { it.average() * 100.0 },
        winnersDipPct = won.takeIf { it.isNotEmpty() }?.let { m -> -m.map { it.adverse }.average() * 100.0 },
        losersRanPct = lost.takeIf { it.isNotEmpty() }?.let { m -> m.map { it.favourable }.average() * 100.0 },
        trades = moves.size,
    )
}
