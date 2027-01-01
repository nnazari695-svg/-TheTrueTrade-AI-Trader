package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.totalsByCurrency

/** The headline figures of one or more bots together: the Summary's cards and the dashboard's key figures. */
internal class SummaryTotals(infos: List<BotGeneralInfo>) {
    val trades: Int = infos.sumOf { it.tradeCount }
    val wins: Int = infos.sumOf { it.winningTrades }
    val losses: Int = infos.sumOf { it.losingTrades }
    /** Of [trades]; 0 from a bot that doesn't send how many are closed. */
    val openTrades: Int = infos.filter { it.closedTradeCount > 0 }.sumOf { (it.tradeCount - it.closedTradeCount).coerceAtLeast(0) }
    /** 0 to 1; 0 with no closed trade. */
    val winrate: Double = if (wins + losses > 0) wins.toDouble() / (wins + losses) else 0.0
    /** Per stake currency: USDT and BTC bots can't be summed. */
    val closedProfit: List<CurrencyAmount> = totalsByCurrency(infos, { it.stakeCurrency }) { it.profitClosedCoin }
    val closedRatio: Double = if (trades > 0) infos.sumOf { it.profitClosedRatioMean * it.tradeCount } / trades else 0.0
    /** [closedProfit] per closed trade, per stake currency; a bot that doesn't send its closed count counts all its trades. */
    val closedPerTrade: List<CurrencyAmount> = run {
        val counts = totalsByCurrency(infos, { it.stakeCurrency }) { (if (it.closedTradeCount > 0) it.closedTradeCount else it.tradeCount).toDouble() }
            .associate { it.currency to it.amount }
        closedProfit.map { total -> counts[total.currency]?.takeIf { it > 0.0 }?.let { total.copy(amount = total.amount / it) } ?: total.copy(amount = 0.0) }
    }
    /** Closed and open trades' profit, per stake currency, and its average per trade. */
    val allProfit: List<CurrencyAmount> = totalsByCurrency(infos, { it.stakeCurrency }) { it.profitAllCoin }
    val allRatio: Double = if (trades > 0) infos.sumOf { it.profitAllRatioMean * it.tradeCount } / trades else 0.0
    val volume: List<CurrencyAmount> = totalsByCurrency(infos, { it.stakeCurrency }) { it.tradingVolume }
    /** The bot with the best pair; null when none has one. */
    val best: BotGeneralInfo? = botWithBestPair(infos)
    val expectancy: Double = tradeWeightedAverage(infos) { it.expectancy }
    val expectancyRatio: Double = tradeWeightedAverage(infos) { it.expectancyRatio }
    val cagr: Double = tradeWeightedAverage(infos) { it.cagr }
    val calmar: Double = tradeWeightedAverage(infos) { it.calmar }
    val sharpe: Double = tradeWeightedAverage(infos) { it.sharpe }
    val sortino: Double = tradeWeightedAverage(infos) { it.sortino }
    val sqn: Double = tradeWeightedAverage(infos) { it.sqn }
    val profitFactor: Double = tradeWeightedAverage(infos) { it.profitFactor }
    /** The worst bot's, in percent. */
    val maxDrawdownPct: Double = infos.maxOfOrNull { it.maxDrawdownPct } ?: 0.0
    /** The worst bot's, by percentage; null when no bot has had one. */
    val maxDrawdown: Drawdown? = infos.filter { it.maxDrawdownPct > 0 }.maxByOrNull { it.maxDrawdownPct }
        ?.let { Drawdown(it.bot.name, it.maxDrawdownPct, it.maxDrawdownAbs, it.stakeCurrency, it.maxDrawdownStart, it.maxDrawdownEnd) }
    /** The bot furthest below its peak now; null when all are at theirs. */
    val currentDrawdown: Drawdown? = infos.filter { it.currentDrawdownPct > 0 }.maxByOrNull { it.currentDrawdownPct }
        ?.let { Drawdown(it.bot.name, it.currentDrawdownPct, it.currentDrawdownAbs, it.stakeCurrency, it.currentDrawdownStart) }
}

/**
 * The bot whose best pair made the most in coin, as FreqTrade picks each bot's own; by percentage
 * when the stake currencies differ or a bot doesn't send the amount. Null when none has a best pair.
 */
internal fun botWithBestPair(infos: List<BotGeneralInfo>): BotGeneralInfo? {
    val withPair = infos.filter { it.bestPair.isNotBlank() }
    val byAmount = withPair.distinctBy { it.stakeCurrency }.size == 1 &&
        withPair.none { it.bestPairProfitAbs == 0.0 && it.bestPairProfit != 0.0 }
    return withPair.maxByOrNull { if (byAmount) it.bestPairProfitAbs else it.bestPairProfit }
}

/** One bot's drawdown: [pct] in percent, [amount] in [currency], and FreqTrade's dates for it ([end] blank while it lasts). */
internal data class Drawdown(
    val botName: String,
    val pct: Double,
    val amount: Double,
    val currency: String,
    val start: String,
    val end: String = ""
)

/** The bot's figures for [direction]'s trades; all of them when the bot doesn't split them. */
internal fun BotGeneralInfo.inDirection(direction: TradeDirection): BotGeneralInfo = when (direction) {
    TradeDirection.LONG -> longInfo ?: this
    TradeDirection.SHORT -> shortInfo ?: this
    TradeDirection.ALL -> this
}

/** The bots' average of a ratio, weighted by their trade count; bots without it (0) don't count. */
internal fun tradeWeightedAverage(infos: List<BotGeneralInfo>, selector: (BotGeneralInfo) -> Double): Double {
    val active = infos.filter { selector(it) != 0.0 && it.tradeCount > 0 }
    val weight = active.sumOf { it.tradeCount }
    return if (weight > 0) active.sumOf { selector(it) * it.tradeCount } / weight else 0.0
}
