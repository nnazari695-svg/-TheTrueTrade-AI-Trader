package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TradeFeeTotalTest {

    private fun trade(
        botId: Long = 1,
        id: Int,
        isShort: Boolean = false,
        feeOpen: Double? = null,
        feeOpenCurrency: String? = null,
        feeClose: Double? = null,
        feeCloseCurrency: String? = null,
        funding: Double? = null
    ) = Trade(
        botId = botId, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = "", closeDate = null, openRate = 1.0, closeRate = null, profitAbs = 0.0,
        profitRatio = 0.0, isOpen = false, leverage = null, isShort = isShort, enterTag = null,
        exitReason = null, feeOpenCost = feeOpen, feeOpenCurrency = feeOpenCurrency,
        feeCloseCost = feeClose, feeCloseCurrency = feeCloseCurrency, fundingFees = funding
    )

    @Test
    fun sumsOpenAndCloseFeesPerCurrencyAndFundingApart() {
        val totals = feeTotalsOf(
            listOf(
                trade(id = 1, feeOpen = 0.1, feeOpenCurrency = "USDT", feeClose = 0.2, feeCloseCurrency = "USDT"),
                trade(id = 2, feeOpen = 0.001, feeOpenCurrency = "BNB", funding = -0.5),
                trade(id = 3, isShort = true, feeOpen = 0.3, feeOpenCurrency = "USDT", funding = 0.25),
                trade(id = 4, funding = 0.0)
            )
        ).associate { Triple(it.isShort, it.kind, it.currency) to it.amount }

        assertEquals(
            mapOf(
                Triple(false, TradeFeeTotal.Kind.FEE, "USDT") to 0.1 + 0.2,
                Triple(false, TradeFeeTotal.Kind.FEE, "BNB") to 0.001,
                Triple(false, TradeFeeTotal.Kind.FUNDING, null) to -0.5,
                Triple(true, TradeFeeTotal.Kind.FEE, "USDT") to 0.3,
                Triple(true, TradeFeeTotal.Kind.FUNDING, null) to 0.25
            ),
            totals
        )
    }
}
