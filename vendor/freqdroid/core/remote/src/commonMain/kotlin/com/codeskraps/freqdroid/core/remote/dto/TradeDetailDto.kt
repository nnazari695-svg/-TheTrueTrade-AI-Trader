package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.TradeOrder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TradeOrderDto(
    @SerialName("order_id") val orderId: String = "",
    @SerialName("ft_order_side") val ftOrderSide: String = "",
    @SerialName("amount") val amount: Double = 0.0,
    @SerialName("safe_price") val safePrice: Double = 0.0,
    @SerialName("order_timestamp") val orderTimestamp: Long? = null,
    @SerialName("ft_order_tag") val ftOrderTag: String? = null,
    @SerialName("is_open") val isOpen: Boolean = false,
    // How much of the order has executed. Absent on very old bots: then a closed order counts
    // as fully filled and an open one as not filled.
    @SerialName("filled") val filled: Double? = null,
    @SerialName("remaining") val remaining: Double? = null,
    @SerialName("order_type") val orderType: String? = null,
    @SerialName("order_filled_timestamp") val orderFilledTimestamp: Long? = null
) {
    val filledAmount: Double get() = filled ?: if (isOpen) 0.0 else amount
}

@Serializable
data class TradeDetailDto(
    @SerialName("trade_id") val tradeId: Int,
    @SerialName("pair") val pair: String,
    @SerialName("is_open") val isOpen: Boolean = false,
    @SerialName("is_short") val isShort: Boolean = false,
    // General
    @SerialName("open_date") val openDate: String,
    @SerialName("open_timestamp") val openDateTimestamp: Long? = null,
    @SerialName("enter_tag") val enterTag: String? = null,
    @SerialName("stake_amount") val stakeAmount: Double,
    @SerialName("leverage") val leverage: Double? = null,
    @SerialName("amount") val amount: Double,
    @SerialName("open_rate") val openRate: Double,
    @SerialName("close_rate") val closeRate: Double? = null,
    @SerialName("close_date") val closeDate: String? = null,
    @SerialName("close_timestamp") val closeDateTimestamp: Long? = null,
    @SerialName("exit_reason") val exitReason: String? = null,
    @SerialName("profit_ratio") val profitRatio: Double = 0.0,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    // Details
    @SerialName("min_rate") val minRate: Double? = null,
    @SerialName("max_rate") val maxRate: Double? = null,
    @SerialName("fee_open") val feeOpen: Double? = null,
    @SerialName("fee_open_cost") val feeOpenCost: Double? = null,
    @SerialName("fee_open_currency") val feeOpenCurrency: String? = null,
    @SerialName("fee_close") val feeClose: Double? = null,
    @SerialName("fee_close_cost") val feeCloseCost: Double? = null,
    @SerialName("fee_close_currency") val feeCloseCurrency: String? = null,
    // Stoploss
    @SerialName("stop_loss_abs") val stopLossAbs: Double? = null,
    @SerialName("stop_loss_ratio") val stopLossRatio: Double? = null,
    @SerialName("initial_stop_loss_abs") val initialStopLossAbs: Double? = null,
    @SerialName("initial_stop_loss_ratio") val initialStopLossRatio: Double? = null,
    @SerialName("open_trade_value") val openTradeValue: Double? = null,
    // Futures/Margin
    @SerialName("trading_mode") val tradingMode: String? = null,
    @SerialName("funding_fees") val fundingFees: Double? = null,
    @SerialName("interest_rate") val interestRate: Double? = null,
    @SerialName("liquidation_price") val liquidationPrice: Double? = null,
    // Orders
    @SerialName("orders") val orders: List<TradeOrderDto> = emptyList(),
    @SerialName("has_open_orders") val hasOpenOrders: Boolean = false,
    // Live fields (OpenTradeSchema)
    @SerialName("current_rate") val currentRate: Double? = null,
    @SerialName("total_profit_abs") val totalProfitAbs: Double? = null,
    @SerialName("total_profit_ratio") val totalProfitRatio: Double? = null,
    @SerialName("stoploss_current_dist_ratio") val stoplossCurrentDistRatio: Double? = null
)

fun TradeOrderDto.toDomain(): TradeOrder = TradeOrder(
    orderId = orderId,
    side = ftOrderSide,
    amount = amount,
    safePrice = safePrice,
    orderTimestamp = orderTimestamp,
    orderTag = ftOrderTag,
    isOpen = isOpen,
    filled = filledAmount,
    orderFilledTimestamp = orderFilledTimestamp
)

fun TradeDetailDto.toDomain(): TradeDetail = TradeDetail(
    tradeId = tradeId,
    pair = pair,
    isOpen = isOpen,
    isShort = isShort,
    openDate = openDate,
    openDateTimestamp = openDateTimestamp,
    enterTag = enterTag,
    stakeAmount = stakeAmount,
    leverage = leverage,
    amount = amount,
    openRate = openRate,
    closeRate = closeRate,
    closeDate = closeDate,
    closeDateTimestamp = closeDateTimestamp,
    exitReason = exitReason,
    profitRatio = profitRatio,
    profitAbs = profitAbs,
    minRate = minRate,
    maxRate = maxRate,
    feeOpen = feeOpen,
    feeOpenCost = feeOpenCost,
    feeOpenCurrency = feeOpenCurrency,
    feeClose = feeClose,
    feeCloseCost = feeCloseCost,
    feeCloseCurrency = feeCloseCurrency,
    stopLossAbs = stopLossAbs,
    stopLossRatio = stopLossRatio,
    initialStopLossAbs = initialStopLossAbs,
    initialStopLossRatio = initialStopLossRatio,
    openTradeValue = openTradeValue,
    tradingMode = tradingMode,
    fundingFees = fundingFees,
    interestRate = interestRate,
    liquidationPrice = liquidationPrice,
    orders = orders.map { it.toDomain() },
    // Older bots lack has_open_orders; the per-order flags say the same thing. Like upstream's
    // Trade.open_orders, an on-exchange stoploss doesn't count (it can't be cancelled here).
    hasOpenOrders = isOpen &&
        (hasOpenOrders || orders.any { it.isOpen && it.ftOrderSide != "stoploss" }),
    currentRate = currentRate?.takeIf { isOpen && it.isFinite() && it > 0.0 },
    totalProfitAbs = totalProfitAbs?.takeIf { isOpen },
    totalProfitRatio = totalProfitRatio?.takeIf { isOpen },
    stoplossCurrentDistRatio = stoplossCurrentDistRatio?.takeIf { isOpen && it.isFinite() }
)
