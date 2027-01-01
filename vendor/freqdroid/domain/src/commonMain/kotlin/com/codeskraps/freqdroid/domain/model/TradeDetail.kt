package com.codeskraps.freqdroid.domain.model

data class TradeOrder(
    val orderId: String,
    val side: String,
    val amount: Double,
    val safePrice: Double,
    val orderTimestamp: Long?,
    val orderTag: String?,
    /** Still working on the exchange: it can fill more, or be cancelled. */
    val isOpen: Boolean = false,
    /** How much has executed so far. */
    val filled: Double = if (isOpen) 0.0 else amount,
    /**
     * When it first filled ([orderTimestamp] is when it was placed); null before it fills, or
     * from a bot too old to send it. A limit order can wait several candles in between.
     */
    val orderFilledTimestamp: Long? = null
) {
    /** Closed without anything executing: cancelled, expired or rejected. */
    val isCancelledUnfilled: Boolean get() = !isOpen && filled <= 0.0

    /**
     * The time the Trade screen lists it with: when a filled order filled (when it was placed, if
     * the bot doesn't send that), and when an open or cancelled one was placed.
     */
    val listedTimestamp: Long?
        get() = orderFilledTimestamp.takeIf { !isOpen && !isCancelledUnfilled } ?: orderTimestamp
}

/** A trade's orders as the Trade screen lists them, each keeping its place (#1, #2, …) in [TradeDetail.orders]. */
data class TradeOrderGroups(
    val open: List<IndexedValue<TradeOrder>>,
    val filled: List<IndexedValue<TradeOrder>>,
    val cancelled: List<IndexedValue<TradeOrder>>
)

/**
 * Open orders (still working), filled ones (all or part executed, partly filled and then
 * cancelled included), and ones that closed with nothing filled.
 */
fun List<TradeOrder>.grouped(): TradeOrderGroups {
    val indexed = withIndex().toList()
    return TradeOrderGroups(
        open = indexed.filter { it.value.isOpen },
        filled = indexed.filter { !it.value.isOpen && !it.value.isCancelledUnfilled },
        cancelled = indexed.filter { it.value.isCancelledUnfilled }
    )
}

data class TradeDetail(
    val tradeId: Int,
    val pair: String,
    val isOpen: Boolean,
    val isShort: Boolean,
    // General
    val openDate: String,
    val openDateTimestamp: Long?,
    val enterTag: String?,
    val stakeAmount: Double,
    val leverage: Double?,
    val amount: Double,
    val openRate: Double,
    val closeRate: Double?,
    val closeDate: String?,
    val closeDateTimestamp: Long?,
    val exitReason: String?,
    val profitRatio: Double,
    val profitAbs: Double,
    // Details
    val minRate: Double?,
    val maxRate: Double?,
    val feeOpen: Double?,
    val feeOpenCost: Double?,
    val feeOpenCurrency: String?,
    val feeClose: Double?,
    val feeCloseCost: Double?,
    val feeCloseCurrency: String?,
    // Stoploss
    val stopLossAbs: Double?,
    val stopLossRatio: Double?,
    val initialStopLossAbs: Double?,
    val initialStopLossRatio: Double?,
    val openTradeValue: Double?,
    // Futures/Margin
    val tradingMode: String?,
    val fundingFees: Double?,
    val interestRate: Double?,
    val liquidationPrice: Double?,
    // Orders
    val orders: List<TradeOrder>,
    /** An entry/exit order is still working on the exchange (it can be cancelled). */
    val hasOpenOrders: Boolean = false,
    // Live fields, open trades only
    val currentRate: Double? = null,
    val totalProfitAbs: Double? = null,
    val totalProfitRatio: Double? = null,
    val stoplossCurrentDistRatio: Double? = null
) {
    /** Best available "now" price: live rate, else close rate, else open rate. */
    val displayRate: Double get() = currentRate ?: closeRate ?: openRate
}
