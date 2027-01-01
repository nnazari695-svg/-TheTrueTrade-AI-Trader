package com.codeskraps.freqdroid.core.local.mapper

import com.codeskraps.freqdroid.core.local.db.TradeEntity
import com.codeskraps.freqdroid.domain.model.Trade

fun TradeEntity.toDomain(): Trade = Trade(
    botId = bot_id,
    tradeId = trade_id.toInt(),
    pair = pair,
    stakeAmount = stake_amount,
    amount = amount,
    openDate = open_date,
    closeDate = close_date,
    openRate = open_rate,
    closeRate = close_rate,
    profitAbs = profit_abs,
    profitRatio = profit_ratio,
    isOpen = is_open != 0L,
    leverage = leverage,
    isShort = is_short != 0L,
    enterTag = enter_tag,
    exitReason = exit_reason,
    feeOpenCost = fee_open_cost,
    feeOpenCurrency = fee_open_currency,
    feeCloseCost = fee_close_cost,
    feeCloseCurrency = fee_close_currency,
    fundingFees = funding_fees,
    maxRate = max_rate,
    minRate = min_rate
)
