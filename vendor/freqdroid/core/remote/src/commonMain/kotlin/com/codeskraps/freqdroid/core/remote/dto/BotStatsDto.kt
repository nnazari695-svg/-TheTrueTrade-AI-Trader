package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.BotApiVersion
import com.codeskraps.freqdroid.domain.model.calmarRatio
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class ProfitDto(
    @SerialName("profit_closed_coin") val profitClosedCoin: Double = 0.0,
    @SerialName("profit_closed_ratio_mean") val profitClosedRatioMean: Double = 0.0,
    @SerialName("profit_closed_ratio") val profitClosedRatio: Double = 0.0,
    @SerialName("profit_all_coin") val profitAllCoin: Double = 0.0,
    @SerialName("profit_all_ratio_mean") val profitAllRatioMean: Double = 0.0,
    @SerialName("profit_all_ratio_sum") val profitAllRatioSum: Double = 0.0,
    @SerialName("profit_all_ratio") val profitAllRatio: Double = 0.0,
    @SerialName("trade_count") val tradeCount: Int = 0,
    @SerialName("closed_trade_count") val closedTradeCount: Int = 0,
    @SerialName("winning_trades") val winningTrades: Int = 0,
    @SerialName("losing_trades") val losingTrades: Int = 0,
    // Extended fields
    @SerialName("avg_duration") val avgDuration: String = "",
    @SerialName("profit_factor") val profitFactor: Double = 0.0,
    @SerialName("winrate") val winrate: Double = 0.0,
    @SerialName("expectancy") val expectancy: Double = 0.0,
    @SerialName("expectancy_ratio") val expectancyRatio: Double = 0.0,
    @SerialName("trading_volume") val tradingVolume: Double = 0.0,
    @SerialName("best_pair") val bestPair: String = "",
    @SerialName("best_pair_profit_ratio") val bestPairProfitRatio: Double = 0.0,
    @SerialName("best_pair_profit_abs") val bestPairProfitAbs: Double = 0.0,
    @SerialName("cagr") val cagr: Double = 0.0,
    @SerialName("calmar") val calmar: Double = 0.0,
    @SerialName("sharpe") val sharpe: Double = 0.0,
    @SerialName("sortino") val sortino: Double = 0.0,
    @SerialName("sqn") val sqn: Double = 0.0,
    @SerialName("max_drawdown_abs") val maxDrawdownAbs: Double = 0.0,
    @SerialName("max_drawdown") val maxDrawdownPct: Double = 0.0,
    @SerialName("max_drawdown_start") val maxDrawdownStart: String = "",
    @SerialName("max_drawdown_end") val maxDrawdownEnd: String = "",
    @SerialName("current_drawdown_abs") val currentDrawdownAbs: Double = 0.0,
    @SerialName("current_drawdown") val currentDrawdownPct: Double = 0.0,
    @SerialName("current_drawdown_start") val currentDrawdownStart: String = "",
    @SerialName("bot_start_timestamp") val botStartTimestamp: Long? = null,
    @SerialName("bot_start_date") val botStartDate: String = "",
    @SerialName("first_trade_timestamp") val firstTradeTimestamp: Long? = null,
    @SerialName("first_trade_date") val firstTradeDate: String = "",
    @SerialName("latest_trade_timestamp") val latestTradeTimestamp: Long? = null,
    @SerialName("latest_trade_date") val latestTradeDate: String = ""
) {
    /**
     * Calmar from the figures around it: bots before FreqTrade 2026.12 send 5.2 times too much ([calmarRatio]),
     * and a fork's or a development version doesn't say which formula it has. [calmar] as sent when there's
     * nothing to work it out from, as without a drawdown, where every version sends the same.
     */
    val correctedCalmar: Double
        get() {
            val first = firstTradeTimestamp ?: return calmar
            val last = latestTradeTimestamp ?: return calmar
            if (closedTradeCount == 0 || first == last || maxDrawdownPct == 0.0) return calmar
            return calmarRatio(profitClosedRatio, first, last, maxDrawdownPct)
        }
}

@Serializable
data class AllProfitDto(
    @SerialName("all")   val all:   ProfitDto = ProfitDto(),
    @SerialName("long")  val long:  ProfitDto? = null,
    @SerialName("short") val short: ProfitDto? = null
)

@Serializable
data class CountDto(
    @SerialName("current") val current: Int = 0,
    @SerialName("max") val max: Int = 0,
    @SerialName("total_stake") val totalStake: Double = 0.0
)

@Serializable
data class CurrencyBalanceDto(
    @SerialName("currency") val currency: String = "",
    @SerialName("balance") val balance: Double = 0.0,
    @SerialName("free") val free: Double = 0.0,
    @SerialName("used") val used: Double = 0.0,
    @SerialName("est_stake") val estStake: Double = 0.0,
    @SerialName("est_stake_bot") val estStakeBot: Double? = null,
    @SerialName("bot_owned") val botOwned: Double? = null,
    @SerialName("stake") val stake: String = "",
    @SerialName("side") val side: String = "",
    @SerialName("is_position") val isPosition: Boolean = false,
    @SerialName("position") val position: Double = 0.0,
    @SerialName("is_bot_managed") val isBotManaged: Boolean? = null
)

@Serializable
data class BalancesDto(
    @SerialName("currencies") val currencies: List<CurrencyBalanceDto> = emptyList(),
    @SerialName("total") val total: Double = 0.0,
    @SerialName("total_bot") val totalBot: Double? = null,
    @SerialName("stake") val stake: String = "",
    @SerialName("note") val note: String = "",
    @SerialName("starting_capital") val startingCapital: Double = 0.0,
    @SerialName("starting_capital_ratio") val startingCapitalRatio: Double = 0.0,
    @SerialName("starting_capital_pct") val startingCapitalPct: Double = 0.0
)

/** The bot-managed part of the balance, summed as `/historic_balance` sums its rows; null with none. */
internal fun BalancesDto.managedTotal(): Double? =
    currencies.filter { it.isBotManaged == true }.takeIf { it.isNotEmpty() }?.sumOf { it.estStake }

@Serializable
data class BotConfigDto(
    // Required: without it a bot would pass for live (FreqTradeApi.botConfig).
    @SerialName("dry_run") val dryRun: Boolean,
    @SerialName("stake_currency") val stakeCurrency: String = "",
    // Extended fields
    @SerialName("version") val version: String = "",
    // JSON float with the minor part in hundredths: 2.50 arrives as 2.5. See BotApiVersion.
    @SerialName("api_version") val apiVersionRaw: Double? = null,
    @SerialName("strategy") val strategy: String = "",
    @SerialName("stake_amount") val stakeAmountRaw: JsonElement? = null,
    @SerialName("unlimited_stake_amount") val unlimitedStakeAmount: Boolean = false,
    @SerialName("max_open_trades") val maxOpenTradesRaw: JsonElement? = null,
    @SerialName("exchange") val exchange: String = "",
    @SerialName("trading_mode") val tradingMode: String = "",
    @SerialName("margin_mode") val marginMode: String = "",
    @SerialName("stoploss_on_exchange") val stoplossOnExchange: Boolean = false,
    @SerialName("demo_trading") val demoTrading: Boolean = false,
    @SerialName("force_entry_enable") val forceEntryEnable: Boolean = false,
    @SerialName("timeframe") val timeframe: String = "",
    @SerialName("timeframe_min") val timeframeMin: Int = 0,
    @SerialName("state") val state: String = "",
    @SerialName("bot_name") val botName: String = "",
    @SerialName("runmode") val runmode: String = "",
    // `trading_mode != "spot"`; from FreqTrade 2026.12 also the strategy's `can_short`.
    // Null when the bot doesn't send it.
    @SerialName("short_allowed") val shortAllowed: Boolean? = null,
    @SerialName("available_capital") val availableCapital: Double? = null,
    @SerialName("position_adjustment_enable") val positionAdjustmentEnable: Boolean = false,
    @SerialName("unfilledtimeout") val unfilledTimeout: JsonElement? = null,
    @SerialName("max_entry_position_adjustment") val maxEntryPositionAdjustmentRaw: JsonElement? = null,
    @SerialName("trailing_stop") val trailingStop: Boolean = false,
    @SerialName("trailing_stop_positive") val trailingStopPositive: Double? = null,
    @SerialName("trailing_stop_positive_offset") val trailingStopPositiveOffset: Double? = null,
    @SerialName("trailing_only_offset_is_reached") val trailingOnlyOffsetIsReached: Boolean = false,
    @SerialName("minimal_roi") val minimalRoi: Map<String, Double?>? = null,
    @SerialName("use_custom_stoploss") val useCustomStoploss: Boolean = false,
    @SerialName("stoploss") val stoploss: Double? = null
) {
    // stake_amount can be a number OR the string "unlimited"
    val stakeAmount: Double? get() = stakeAmountRaw?.jsonPrimitive?.doubleOrNull
    val isUnlimitedStake: Boolean get() =
        unlimitedStakeAmount || stakeAmountRaw?.jsonPrimitive?.content == "unlimited"

    val apiVersion: BotApiVersion? get() = BotApiVersion.fromApiFloat(apiVersionRaw)

    // max_open_trades can be -1.0 (float) or an integer; -1 means unlimited
    val maxOpenTrades: Int get() = maxOpenTradesRaw?.jsonPrimitive?.doubleOrNull?.toInt() ?: 0

    // An int, -1 (or a float infinity, sent as -1) for no limit; null when the bot doesn't send it.
    val maxEntryPositionAdjustment: Int? get() = maxEntryPositionAdjustmentRaw?.jsonPrimitive?.doubleOrNull?.let { if (it.isInfinite() || it < 0) -1 else it.toInt() }
}
