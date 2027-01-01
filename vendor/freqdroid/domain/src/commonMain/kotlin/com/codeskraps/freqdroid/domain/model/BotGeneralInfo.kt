package com.codeskraps.freqdroid.domain.model

data class BotGeneralInfo(
    val bot: Bot,
    // Config
    val freqtradeVersion: String = "",
    val strategy: String = "",
    val stakeAmount: String = "",       // e.g. "10x" or "unlimited"
    val stakeCurrency: String = "",
    val exchange: String = "",
    val tradingMode: String = "",       // "spot" | "futures" | "margin"
    val marginMode: String = "",        // "cross" | "isolated" | ""
    val maxOpenTrades: Int = 0,         // -1 = unlimited
    val stoplossOnExchange: Boolean = false,
    /** The bot trades on the exchange's demo account (`exchange.demo_trading`). */
    val demoTrading: Boolean = false,
    val forceEntryEnable: Boolean = false,
    val shortAllowed: Boolean = false,
    val isLive: Boolean = false,
    val botState: String = "",            // "running" | "paused" | "stopped" | "reload_config"
    val timeframe: String = "",
    val timeframeMin: Int = 0,
    val botName: String = "",
    val runmode: String = "",
    val availableCapital: Double? = null,
    val positionAdjustmentEnable: Boolean = false,
    /** How many adds a trade may get (`max_entry_position_adjustment`); -1 no limit, null not sent. */
    val maxEntryPositionAdjustment: Int? = null,
    val trailingStop: Boolean = false,
    val trailingStopPositive: Double? = null,
    val trailingStopPositiveOffset: Double? = null,
    val trailingOnlyOffsetIsReached: Boolean = false,
    /** The profit ratio it takes from each minute of a trade on, the earliest first; empty when it doesn't say. */
    val roi: List<Pair<Int, Double>> = emptyList(),
    val useCustomStoploss: Boolean = false,
    val stoploss: Double? = null,
    // Profit summary
    val profitClosedCoin: Double = 0.0,
    val profitClosedRatioMean: Double = 0.0,  // avg per-trade closed profit
    val profitClosedRatio: Double = 0.0,       // total closed ROI vs starting balance
    val profitAllCoin: Double = 0.0,
    val profitAllRatioMean: Double = 0.0,      // avg per-trade profit (all trades)
    val profitAllRatioSum: Double = 0.0,       // sum of ratios (used in summary ∑)
    val profitAllRatio: Double = 0.0,          // total ROI vs starting balance
    val tradeCount: Int = 0,
    val closedTradeCount: Int = 0,
    val winningTrades: Int = 0,
    val losingTrades: Int = 0,
    val avgDuration: String = "",
    val profitFactor: Double = 0.0,
    val winrate: Double = 0.0,
    val expectancy: Double = 0.0,
    val expectancyRatio: Double = 0.0,
    val tradingVolume: Double = 0.0,
    val bestPair: String = "",
    val bestPairProfit: Double = 0.0,
    /** The best pair's profit in the stake currency (FreqTrade's best_pair_profit_abs). */
    val bestPairProfitAbs: Double = 0.0,
    // Advanced metrics
    val cagr: Double = 0.0,
    val calmar: Double = 0.0,
    val sharpe: Double = 0.0,
    val sortino: Double = 0.0,
    val sqn: Double = 0.0,
    // Drawdown
    val maxDrawdownAbs: Double = 0.0,
    val maxDrawdownPct: Double = 0.0,
    val maxDrawdownStart: String = "",
    val maxDrawdownEnd: String = "",
    val currentDrawdownAbs: Double = 0.0,
    val currentDrawdownPct: Double = 0.0,
    val currentDrawdownStart: String = "",
    // Timestamps
    val botStartDate: String = "",
    val firstTradeDate: String = "",
    val latestTradeDate: String = "",
    // Direction filter (ALL / LONG / SHORT)
    val directionFilter: TradeDirection = TradeDirection.ALL,
    // Per-direction breakdowns from /profit_all (null if bot only supports /profit)
    val longInfo: BotGeneralInfo? = null,
    val shortInfo: BotGeneralInfo? = null
)

enum class TradeDirection { ALL, LONG, SHORT }
