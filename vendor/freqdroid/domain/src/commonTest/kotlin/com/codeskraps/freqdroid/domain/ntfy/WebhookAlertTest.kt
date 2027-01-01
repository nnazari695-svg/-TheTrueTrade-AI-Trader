package com.codeskraps.freqdroid.domain.ntfy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebhookAlertTest {

    // The documented liquidation_warning template, rendered with RPCLiquidationWarningMsg
    // field values the way FreqTrade's str.format would.
    private val liquidation =
        "Liquidation warning (#42)\nshort ETH/USDT:USDT 10.0x @ 2611.500000 | liquidation 2740.120000\n" +
            "15% of the margin distance left | 1/3 positions at risk"

    @Test
    fun liquidationWarningIsTradeLinked() {
        assertEquals(42, WebhookAlert.tradeId(liquidation))
        assertTrue(WebhookAlert.isLiquidationWarning(liquidation))
    }

    @Test
    fun liquidationMarkerVariants() {
        assertTrue(WebhookAlert.isLiquidationWarning("*LIQUIDATION WARNING* BTC (#7)"))
        assertTrue(WebhookAlert.isLiquidationWarning("whatever", title = "Liquidation warning"))
        assertTrue(WebhookAlert.isLiquidationWarning("{\"pair\": \"BTC\"}", type = "liquidation_warning"))
        assertTrue(WebhookAlert.isLiquidationWarning("type liquidation_warning (#3)"))
    }

    @Test
    fun ordinaryEventsAreNotLiquidation() {
        val entry = "Trade opened (#12)\nBTC/USDT @ 97000.000000 | stake 100.00 USDT"
        val exit = "Trade closed (#12)\nBTC/USDT | profit -3.10 USDT (-3.10%)\nexit_reason: liquidation"
        assertFalse(WebhookAlert.isLiquidationWarning(entry, title = "MyBot", type = "entry"))
        // A position that was liquidated is a closed-trade event, not a warning.
        assertFalse(WebhookAlert.isLiquidationWarning(exit, title = "MyBot", type = "exit"))
        assertEquals(12, WebhookAlert.tradeId(exit))
    }

    @Test
    fun statusMessagesHaveNoTrade() {
        assertNull(WebhookAlert.tradeId("Status: running"))
        assertNull(WebhookAlert.tradeId("Warning: # not a trade"))
    }
}
