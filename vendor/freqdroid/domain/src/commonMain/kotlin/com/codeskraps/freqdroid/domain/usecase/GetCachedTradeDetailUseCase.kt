package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.TradeOrder

/**
 * A trade's details from the local cache, for when the bot can't be reached: the figures the
 * trade lists keep and its fills. Null when the trade isn't cached. What only `/trade/{id}`
 * sends (stoploss, rates' extremes on old bots, futures details, working orders) is left out.
 */
class GetCachedTradeDetailUseCase(
    private val local: TradeLocalDataSource
) {
    suspend operator fun invoke(botId: Long, tradeId: Int): TradeDetail? {
        val trade = local.getTrade(botId, tradeId) ?: return null
        return trade.toCachedDetail(local.getFillsForTrade(botId, tradeId))
    }
}

/** [TradeDetail] from a cached [Trade] and its [fills]; see [GetCachedTradeDetailUseCase]. */
fun Trade.toCachedDetail(fills: List<Fill>): TradeDetail = TradeDetail(
    tradeId = tradeId,
    pair = pair,
    isOpen = isOpen,
    isShort = isShort,
    openDate = openDate,
    openDateTimestamp = null,
    enterTag = enterTag,
    stakeAmount = stakeAmount,
    leverage = leverage,
    amount = amount,
    openRate = openRate,
    closeRate = closeRate,
    closeDate = closeDate,
    closeDateTimestamp = null,
    exitReason = exitReason,
    profitRatio = profitRatio,
    profitAbs = profitAbs,
    minRate = minRate,
    maxRate = maxRate,
    feeOpen = null,
    feeOpenCost = feeOpenCost,
    feeOpenCurrency = feeOpenCurrency,
    feeClose = null,
    feeCloseCost = feeCloseCost,
    feeCloseCurrency = feeCloseCurrency,
    stopLossAbs = null,
    stopLossRatio = null,
    initialStopLossAbs = null,
    initialStopLossRatio = null,
    openTradeValue = null,
    tradingMode = null,
    fundingFees = fundingFees,
    interestRate = null,
    liquidationPrice = null,
    orders = fills.sortedBy { it.orderTimestamp ?: Long.MIN_VALUE }.map {
        TradeOrder(
            orderId = it.orderId,
            side = it.side,
            amount = it.amount,
            safePrice = it.safePrice,
            orderTimestamp = it.orderTimestamp,
            orderTag = it.orderTag
        )
    },
    hasOpenOrders = false
)
