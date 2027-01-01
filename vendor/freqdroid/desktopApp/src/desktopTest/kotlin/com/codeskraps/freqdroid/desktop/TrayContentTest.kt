package com.codeskraps.freqdroid.desktop

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrayContentTest {

    private val main = Bot(id = 1, name = "Main", apiUrl = "http://a", username = "u", password = "p")
    private val alt = main.copy(id = 2, name = "Alt", apiUrl = "http://b")

    private fun trade(botId: Long, id: Int, open: Boolean, profit: Double = 0.0, pair: String = "BTC/USDT") = Trade(
        botId = botId, tradeId = id, pair = pair, stakeAmount = 100.0, amount = 0.001,
        openDate = "2026-12-18 09:00:00", closeDate = if (open) null else "2026-12-18 10:00:00",
        openRate = 1.0, closeRate = if (open) null else 1.0, profitAbs = profit, profitRatio = 0.0,
        isOpen = open, leverage = null, isShort = false, enterTag = null, exitReason = null,
    )

    @Test
    fun linesPerBotAndADayTotal() {
        val content = trayContent(
            bots = listOf(main, alt),
            open = listOf(trade(1, 1, true), trade(1, 2, true), trade(2, 3, true)),
            closedToday = listOf(trade(1, 4, false, 2.5), trade(2, 5, false, -0.5)),
            connected = setOf(1L),
            unreachable = setOf(2L),
            listening = true,
        )
        assertEquals("Today +2.00 USDT · 3 open trades", content.summary)
        assertEquals(
            listOf("Main — live · 2 open · +2.50 USDT today", "Alt — not answering · 1 open · -0.50 USDT today"),
            content.bots.map { it.line },
        )
        assertTrue(content.attention)
    }

    @Test
    fun aQuietDay() {
        val content = trayContent(listOf(main), listOf(trade(1, 1, true)), emptyList(), emptySet(), emptySet(), listening = false)
        assertEquals("Today nothing closed · 1 open trade", content.summary)
        assertEquals("Main — 1 open", content.bots.single().line)
        assertFalse(content.attention)
    }

    @Test
    fun noBots() {
        assertNull(trayContent(emptyList(), emptyList(), emptyList(), emptySet(), emptySet(), true).summary)
    }

    @Test
    fun currenciesStayApart() {
        assertEquals(
            "+1.00 USDT, -0.0005 BTC",
            profitText(listOf(trade(1, 1, false, 0.5), trade(1, 2, false, 0.5), trade(1, 3, false, -0.0005, "ETH/BTC"))),
        )
    }
}
