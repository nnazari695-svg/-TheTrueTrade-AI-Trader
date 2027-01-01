package com.codeskraps.freqdroid.domain.model

data class Trade(
    val botId: Long,
    val tradeId: Int,
    val pair: String,
    val stakeAmount: Double,
    val amount: Double,
    val openDate: String,
    val closeDate: String?,
    val openRate: Double,
    val closeRate: Double?,
    val profitAbs: Double,
    val profitRatio: Double,
    val isOpen: Boolean,
    val leverage: Double?,
    val isShort: Boolean,
    val enterTag: String?,
    val exitReason: String?,
    /** Fees in [feeOpenCurrency] / [feeCloseCurrency], which need not be the stake currency. */
    val feeOpenCost: Double? = null,
    val feeOpenCurrency: String? = null,
    val feeCloseCost: Double? = null,
    val feeCloseCurrency: String? = null,
    /** Futures funding in the stake currency: positive received, negative paid. */
    val fundingFees: Double? = null,
    /** The highest and lowest price FreqTrade saw while the trade was open; null when not sent. */
    val maxRate: Double? = null,
    val minRate: Double? = null,
    // Live open-trade fields from /status. Not persisted (no tradeEntity columns): the local
    // data source keeps the latest values in memory and merges them into observeOpenTrades(),
    // so they are null until the first /status fetch after app start.
    /** Exit-side price the bot last saw for this pair. */
    val currentRate: Double? = null,
    /** Profit including partial exits already realised (API 2.25+). */
    val totalProfitAbs: Double? = null,
    val totalProfitRatio: Double? = null,
    /** (stoploss - current rate) / current rate; negative for a long above its stop. */
    val stoplossCurrentDistRatio: Double? = null,
    /** Fee per order as a ratio of its value (0.001 is 0.1 %). */
    val feeOpenRate: Double? = null,
    val feeCloseRate: Double? = null,
    val hasOpenOrders: Boolean = false,
    /** Resting orders from /status (live, like the fields above). See [openOrders]. */
    val openOrders: List<OpenOrder> = emptyList()
) {
    /** Best available "now" price: live rate, else close rate, else open rate. */
    val displayRate: Double get() = currentRate ?: closeRate ?: openRate

    /**
     * Open, but no entry order has filled yet: only a resting entry order (amount is 0 until
     * the first fill, and open_rate is that order's price). FreqTrade still counts it as an
     * open trade and it takes a max_open_trades slot; the app lists it under Orders, not
     * Positions.
     */
    val isPendingEntry: Boolean get() = isOpen && amount <= 0.0
}
