package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.OrderKind
import com.codeskraps.freqdroid.domain.model.Trade
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TradeDto(
    @SerialName("trade_id") val tradeId: Int,
    @SerialName("pair") val pair: String,
    @SerialName("stake_amount") val stakeAmount: Double,
    @SerialName("amount") val amount: Double,
    @SerialName("open_date") val openDate: String,
    @SerialName("close_date") val closeDate: String? = null,
    @SerialName("open_rate") val openRate: Double,
    @SerialName("close_rate") val closeRate: Double? = null,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    @SerialName("profit_ratio") val profitRatio: Double = 0.0,
    @SerialName("is_open") val isOpen: Boolean = false,
    @SerialName("leverage") val leverage: Double? = null,
    @SerialName("is_short") val isShort: Boolean = false,
    @SerialName("enter_tag") val enterTag: String? = null,
    @SerialName("exit_reason") val exitReason: String? = null,
    @SerialName("orders") val orders: List<TradeOrderDto> = emptyList(),
    @SerialName("has_open_orders") val hasOpenOrders: Boolean = false,
    // Fee costs are in their own currency (the stake currency, the base coin, or BNB and the
    // like); funding fees are in the stake currency, positive when received.
    @SerialName("fee_open") val feeOpen: Double? = null,
    @SerialName("fee_close") val feeClose: Double? = null,
    @SerialName("fee_open_cost") val feeOpenCost: Double? = null,
    @SerialName("fee_open_currency") val feeOpenCurrency: String? = null,
    @SerialName("fee_close_cost") val feeCloseCost: Double? = null,
    @SerialName("fee_close_currency") val feeCloseCurrency: String? = null,
    @SerialName("funding_fees") val fundingFees: Double? = null,
    // The highest and lowest price seen while the trade was open (FreqTrade's MFE/MAE inputs).
    @SerialName("max_rate") val maxRate: Double? = null,
    @SerialName("min_rate") val minRate: Double? = null,
    // OpenTradeSchema only (/status, /trade/{id}); absent on /trades. current_rate can come
    // back null when the exchange rate lookup failed (NaN upstream).
    @SerialName("current_rate") val currentRate: Double? = null,
    @SerialName("total_profit_abs") val totalProfitAbs: Double? = null,
    @SerialName("total_profit_ratio") val totalProfitRatio: Double? = null,
    @SerialName("stoploss_current_dist_ratio") val stoplossCurrentDistRatio: Double? = null
)

@Serializable
data class TradesResponse(
    val trades: List<TradeDto>,
    @SerialName("trades_count") val tradesCount: Int = 0,
    @SerialName("total_trades") val totalTrades: Int = 0
)

fun TradeDto.toDomain(botId: Long): Trade = Trade(
    botId = botId,
    tradeId = tradeId,
    pair = pair,
    stakeAmount = stakeAmount,
    amount = amount,
    openDate = openDate,
    closeDate = closeDate,
    openRate = openRate,
    closeRate = closeRate,
    profitAbs = profitAbs,
    profitRatio = profitRatio,
    isOpen = isOpen,
    leverage = leverage,
    isShort = isShort,
    enterTag = enterTag,
    exitReason = exitReason,
    feeOpenCost = feeOpenCost?.takeIf { it.isFinite() },
    feeOpenCurrency = feeOpenCurrency,
    feeCloseCost = feeCloseCost?.takeIf { it.isFinite() },
    feeCloseCurrency = feeCloseCurrency,
    fundingFees = fundingFees?.takeIf { it.isFinite() },
    maxRate = maxRate?.takeIf { it.isFinite() && it > 0.0 },
    minRate = minRate?.takeIf { it.isFinite() && it > 0.0 },
    currentRate = currentRate?.takeIf { isOpen && it.isFinite() && it > 0.0 },
    totalProfitAbs = totalProfitAbs?.takeIf { isOpen },
    totalProfitRatio = totalProfitRatio?.takeIf { isOpen },
    stoplossCurrentDistRatio = stoplossCurrentDistRatio?.takeIf { isOpen && it.isFinite() },
    feeOpenRate = feeOpen?.takeIf { isOpen && it.isFinite() },
    feeCloseRate = feeClose?.takeIf { isOpen && it.isFinite() },
    hasOpenOrders = isOpen && hasOpenOrders,
    openOrders = if (isOpen) openOrdersToDomain(botId) else emptyList()
)

private fun TradeDto.openOrdersToDomain(botId: Long): List<OpenOrder> =
    orders.filter { it.isOpen && it.ftOrderSide != "stoploss" }.map { o ->
        OpenOrder(
            botId = botId,
            tradeId = tradeId,
            pair = pair,
            isShort = isShort,
            orderId = o.orderId,
            side = o.ftOrderSide,
            orderType = o.orderType,
            remaining = o.remaining ?: (o.amount - o.filledAmount),
            price = o.safePrice,
            orderTimestamp = o.orderTimestamp,
            orderTag = o.ftOrderTag,
            currentRate = currentRate?.takeIf { it.isFinite() && it > 0.0 },
            kind = kindOf(o)
        )
    }

/**
 * What a resting order will do once filled. An entry adds when another entry has filled before
 * it. The trade's amount isn't reduced by an exit that has only partly filled, so an exit's whole
 * size is compared with it; 1 % less still closes the position (fees paid in the coin, rounding).
 */
private fun TradeDto.kindOf(order: TradeOrderDto): OrderKind {
    val entrySide = if (isShort) "sell" else "buy"
    fun TradeOrderDto.isEntry() = ftOrderSide.lowercase() == entrySide
    return when {
        order.isEntry() ->
            if (orders.any { it !== order && it.isEntry() && it.filledAmount > 0.0 }) OrderKind.ADD else OrderKind.ENTRY
        order.amount < amount * 0.99 -> OrderKind.TRIM
        else -> OrderKind.EXIT
    }
}

/**
 * The executed part of each order, open trades' included: an order that hasn't filled (a
 * resting entry, a cancelled DCA step) is no fill, and a partly filled one counts what filled.
 * Fills are stored by order id, so a partial fill grows in place and the row stays the same
 * once the trade closes.
 */
fun TradeDto.fillsToDomain(botId: Long): List<Fill> =
    orders.filter { it.filledAmount > 0.0 }.map { o ->
        Fill(
            botId = botId,
            tradeId = tradeId,
            pair = pair,
            isShort = isShort,
            orderId = o.orderId,
            side = o.ftOrderSide,
            amount = o.filledAmount,
            safePrice = o.safePrice,
            orderTimestamp = o.orderFilledTimestamp ?: o.orderTimestamp,
            orderTag = o.ftOrderTag
        )
    }
