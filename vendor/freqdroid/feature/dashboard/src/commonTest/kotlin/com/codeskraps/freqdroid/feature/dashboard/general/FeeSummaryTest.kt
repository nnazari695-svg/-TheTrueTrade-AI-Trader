package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal.Kind.FEE
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal.Kind.FUNDING
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import kotlin.test.Test
import kotlin.test.assertEquals

class FeeSummaryTest {

    private val totals = listOf(
        TradeFeeTotal(botId = 1, isShort = false, kind = FEE, currency = "USDT", amount = 1.0),
        TradeFeeTotal(botId = 1, isShort = false, kind = FEE, currency = null, amount = 0.5),
        TradeFeeTotal(botId = 1, isShort = false, kind = FEE, currency = "BNB", amount = 0.01),
        TradeFeeTotal(botId = 1, isShort = true, kind = FEE, currency = "USDT", amount = 2.0),
        TradeFeeTotal(botId = 1, isShort = true, kind = FUNDING, currency = null, amount = -0.3),
        TradeFeeTotal(botId = 2, isShort = false, kind = FEE, currency = "BTC", amount = 0.0001),
        TradeFeeTotal(botId = 2, isShort = false, kind = FUNDING, currency = null, amount = 0.0002),
        TradeFeeTotal(botId = 3, isShort = false, kind = FEE, currency = "USDT", amount = 99.0)
    )
    private val bots = listOf(1L to "USDT", 2L to "BTC")

    @Test
    fun allDirectionsTotalsPerCurrencyAndSkipsBotsOutOfView() {
        val summary = feeSummary(totals, bots, TradeDirection.ALL)
        assertEquals(
            listOf(CurrencyAmount("USDT", 3.5), CurrencyAmount("BNB", 0.01), CurrencyAmount("BTC", 0.0001)),
            summary.fees
        )
        assertEquals(listOf(CurrencyAmount("USDT", -0.3), CurrencyAmount("BTC", 0.0002)), summary.funding)
    }

    @Test
    fun directionFilterKeepsOneSide() {
        val short = feeSummary(totals, bots, TradeDirection.SHORT)
        assertEquals(listOf(CurrencyAmount("USDT", 2.0)), short.fees)
        assertEquals(listOf(CurrencyAmount("USDT", -0.3)), short.funding)

        val long = feeSummary(totals, listOf(1L to "USDT"), TradeDirection.LONG)
        assertEquals(listOf(CurrencyAmount("USDT", 1.5), CurrencyAmount("BNB", 0.01)), long.fees)
        assertEquals(emptyList(), long.funding)
    }
}
