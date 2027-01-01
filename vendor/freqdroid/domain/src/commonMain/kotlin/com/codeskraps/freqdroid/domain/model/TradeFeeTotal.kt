package com.codeskraps.freqdroid.domain.model

/**
 * What one bot's cached trades (open ones included) paid in fees, or got in futures funding,
 * for one direction. FreqTrade's summary endpoints have no such totals: they come from the
 * trades themselves.
 */
data class TradeFeeTotal(
    val botId: Long,
    val isShort: Boolean,
    val kind: Kind,
    /** The fee's currency; null for funding (the stake currency) or a fee with none reported. */
    val currency: String?,
    /** Fees: the cost paid. Funding: positive received, negative paid. */
    val amount: Double
) {
    enum class Kind { FEE, FUNDING }
}

/** [trades] reduced to [TradeFeeTotal]s, as the trade table's `selectFeeTotals` does. */
fun feeTotalsOf(trades: List<Trade>): List<TradeFeeTotal> {
    data class Key(val botId: Long, val isShort: Boolean, val kind: TradeFeeTotal.Kind, val currency: String?)
    val sums = LinkedHashMap<Key, Double>()
    fun add(key: Key, amount: Double) { sums[key] = (sums[key] ?: 0.0) + amount }
    trades.forEach { t ->
        t.feeOpenCost?.let { add(Key(t.botId, t.isShort, TradeFeeTotal.Kind.FEE, t.feeOpenCurrency), it) }
        t.feeCloseCost?.let { add(Key(t.botId, t.isShort, TradeFeeTotal.Kind.FEE, t.feeCloseCurrency), it) }
        t.fundingFees?.takeIf { it != 0.0 }?.let { add(Key(t.botId, t.isShort, TradeFeeTotal.Kind.FUNDING, null), it) }
    }
    return sums.map { (k, v) -> TradeFeeTotal(k.botId, k.isShort, k.kind, k.currency, v) }
}
