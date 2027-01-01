package com.codeskraps.freqdroid.domain.model

/**
 * One saved backtest on a webserver (`GET /backtest/history`): a file can hold several strategies,
 * each a run of its own, so [filename] and [strategy] together name it.
 */
data class BacktestRun(
    val filename: String,
    val strategy: String,
    val runId: String = "",
    /** When it was run, epoch ms. */
    val ranAtMs: Long = 0L,
    val notes: String = "",
    /** The stretch it traded, epoch ms; null from a file that doesn't say. */
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val timeframe: String = "",
    /** The shorter timeframe it looked inside candles with; blank without one. */
    val timeframeDetail: String = ""
)

/**
 * A saved backtest, in the shapes the Stats pages read a bot's trades and figures in.
 * Everything belongs to [BACKTEST_BOT_ID]: a result has no bot.
 */
data class BacktestResult(
    val filename: String,
    val strategy: String,
    /** The run's figures: FreqTrade's own where its report has them. */
    val info: BotGeneralInfoSnapshot,
    /** Oldest first, numbered by when they opened: FreqTrade doesn't keep their ids. */
    val trades: List<Trade>,
    val fills: List<Fill>,
    val balance: BalanceInfo,
    /** The balance after each closed trade; [BacktestDataSource.equity][com.codeskraps.freqdroid.domain.datasource.BacktestDataSource.equity] has it by the candle. */
    val equity: WalletHistory,
    val report: BacktestReport,
    /** What it ran with, in FreqTrade's order. */
    val settings: List<BacktestSetting>,
    /** The stretch it traded, epoch ms. */
    val fromMs: Long,
    val toMs: Long
) {
    /**
     * A moment in its last day (UTC) with anything in it: most end at a midnight, which is the
     * start of a day without trades, unless some closed right then.
     */
    val lastDayMs: Long = maxOf(toMs - 1, trades.maxOfOrNull { it.closeDate?.let(::tradeTimeMs) ?: 0L } ?: 0L)
}

/** One of a backtest's settings. [isAmount]: money, hidden with the other amounts. */
data class BacktestSetting(val name: String, val value: String, val isAmount: Boolean = false)

/** The bot id a result's trades carry; saved bots count from 1. */
const val BACKTEST_BOT_ID: Long = -1L

/** What FreqTrade's report says of a backtest that a bot has no figure for. Null: not in the file. */
data class BacktestReport(
    /** The chance of these profits by luck alone, 0 to 1. */
    val pValue: Double? = null,
    /** How the run's pairs did on average, as a ratio. */
    val marketChange: Double? = null,
    /** Trades that closed flat; the app counts them as won, as FreqTrade's bots do. */
    val draws: Int = 0,
    val rejectedSignals: Int? = null,
    val timedOutEntries: Int? = null,
    val timedOutExits: Int? = null,
    val cancelledTradeEntries: Int? = null,
    val cancelledEntryOrders: Int? = null,
    val replacedEntryOrders: Int? = null,
    val minBalance: Double? = null,
    val maxBalance: Double? = null,
    /** The worst drop of the whole wallet, open trades included, as a ratio and in the stake currency. */
    val walletDrawdown: Double? = null,
    val walletDrawdownAbs: Double? = null
)

/**
 * At most about [max] of these points, oldest first: of each stretch its lowest and highest, so a
 * thinned curve keeps every peak and drop a chart would show.
 */
fun List<WalletPoint>.thinned(max: Int): List<WalletPoint> {
    if (size <= max || max < 4) return this
    val stretches = (max - 2) / 2
    val inner = size - 2
    return buildList(max) {
        add(this@thinned.first())
        for (i in 0 until stretches) {
            val from = 1 + (inner.toLong() * i / stretches).toInt()
            val until = 1 + (inner.toLong() * (i + 1) / stretches).toInt()
            var low = from
            var high = from
            for (j in from until until) {
                if (this@thinned[j].totalQuote < this@thinned[low].totalQuote) low = j
                if (this@thinned[j].totalQuote > this@thinned[high].totalQuote) high = j
            }
            add(this@thinned[minOf(low, high)])
            if (low != high) add(this@thinned[maxOf(low, high)])
        }
        add(this@thinned.last())
    }
}
