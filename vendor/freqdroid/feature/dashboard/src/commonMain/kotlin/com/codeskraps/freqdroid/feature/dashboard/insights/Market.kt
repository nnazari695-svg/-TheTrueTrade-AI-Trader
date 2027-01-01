package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs

/** A bot's pair: prices are asked for and told apart by both. */
internal data class BotPair(val botId: Long, val pair: String)

/** One pair, held from its first trade to now, against what the bots made on it. */
internal data class PairVsHeld(
    val pair: String,
    /** How far the price moved since the first trade's entry, in percent. */
    val heldPct: Double,
    /** The profit on the pair, open trades included, in percent of one average stake: what [heldPct] is on that stake. */
    val botPct: Double,
    /** No current price: [heldPct] goes to the last price a trade had. */
    val isStale: Boolean,
) {
    val aheadPct: Double get() = botPct - heldPct
}

/** The pairs the bots traded against holding them: [MarketPage]. */
internal data class Market(
    /** How far the bot is ahead of holding, the furthest first. */
    val pairs: List<PairVsHeld>,
    /** The first trade's open. */
    val sinceMs: Long?,
) {
    /** The average pair's move, each counting the same, as FreqTrade's backtests count market change. */
    val changePct: Double get() = pairs.sumOf { it.heldPct } / pairs.size
    val beaten: Int get() = pairs.count { it.aheadPct > 0.0 }
    val stale: Int get() = pairs.count { it.isStale }
}

/**
 * [trades] (open and closed, in one currency) against the pairs' own moves. FreqTrade's API has no
 * price history as long as a bot's, so a pair starts at its first trade's entry price; [prices] are
 * the current ones, an open trade's live rate going first. Null without a filled trade.
 */
internal fun market(trades: List<Trade>, prices: Map<BotPair, Double>): Market? {
    val filled = trades.filter { !it.isPendingEntry && it.openRate > 0.0 }
    val pairs = filled.groupBy { it.pair }.mapNotNull { (pair, all) ->
        val first = all.minWith(compareBy({ it.openDate }, { it.tradeId })).openRate
        val now = all.firstNotNullOfOrNull { t -> t.currentRate?.takeIf { t.isOpen } }
            ?: all.firstNotNullOfOrNull { prices[BotPair(it.botId, pair)] }
        val last = now ?: all.maxBy { it.closeDate ?: it.openDate }.displayRate
        // Two bots on a pair put in a stake each.
        val stake = all.groupBy { it.botId }.values.sumOf { own -> own.sumOf { it.stakeAmount } / own.size }
        if (stake <= 0.0) return@mapNotNull null
        PairVsHeld(
            pair = pair,
            heldPct = (last / first - 1.0) * 100.0,
            botPct = all.sumOf { it.totalProfitAbs ?: it.profitAbs } / stake * 100.0,
            isStale = now == null,
        )
    }.sortedByDescending { it.aheadPct }
    if (pairs.isEmpty()) return null
    return Market(pairs, filled.mapNotNull { parseDateToEpochMs(it.openDate) }.minOrNull())
}
