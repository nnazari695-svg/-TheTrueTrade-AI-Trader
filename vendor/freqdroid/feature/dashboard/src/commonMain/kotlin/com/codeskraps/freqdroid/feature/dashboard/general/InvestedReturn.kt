package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.feature.common.util.totalsByCurrency

/** What was put into one or more bots of one stake currency, and the profit on it, open trades included. */
internal data class InvestedReturn(val currency: String, val invested: Double, val profit: Double) {
    val isLoss: Boolean get() = profit < 0
    /** What the two come to now. */
    val worth: Double get() = invested + profit
    /** The profit over what was invested, in percent. */
    val pct: Double get() = profit / invested * 100.0
    /**
     * The coloured part of the ring, 0 to 1. A ring can't have a negative slice, so a profit is its
     * share of what it's all worth now, and a loss its share of what was invested.
     */
    val slice: Double get() = if (isLoss) (-profit / invested).coerceAtMost(1.0) else profit / worth
}

/** [info]'s own; null while its starting capital isn't known. */
internal fun investedReturn(info: BotGeneralInfo, balance: BalanceInfo?): InvestedReturn? =
    balance?.takeIf { it.startingCapital > 0.0 }?.let { InvestedReturn(info.stakeCurrency.trim(), it.startingCapital, info.profitAllCoin) }

/**
 * [infos]' together, one per stake currency. A currency with a bot whose starting capital isn't
 * known is left out, since its total would be short of that bot.
 */
internal fun investedReturns(infos: List<BotGeneralInfo>, balances: Map<Long, BalanceInfo>): List<InvestedReturn> {
    val known = infos.map { it to investedReturn(it, balances[it.bot.id]) }
    val incomplete = known.filter { it.second == null }.map { it.first.stakeCurrency.trim() }.toSet()
    val complete = known.mapNotNull { it.second }.filter { it.currency !in incomplete }
    val profits = totalsByCurrency(complete, { it.currency }) { it.profit }.associate { it.currency to it.amount }
    return totalsByCurrency(complete, { it.currency }) { it.invested }
        .map { InvestedReturn(it.currency, it.amount, profits.getValue(it.currency)) }
}
