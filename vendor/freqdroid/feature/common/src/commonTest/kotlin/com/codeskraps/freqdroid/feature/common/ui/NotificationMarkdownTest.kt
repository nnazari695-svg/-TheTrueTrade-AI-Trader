package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationMarkdownTest {

    private fun boldRuns(text: String): List<String> {
        val parsed = parseNotificationMarkdown(text)
        return parsed.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
            .map { parsed.text.substring(it.start, it.end) }
    }

    private fun codeRuns(text: String): List<String> {
        val parsed = parseNotificationMarkdown(text)
        return parsed.spanStyles.filter { it.item.fontFamily == FontFamily.Monospace }
            .map { parsed.text.substring(it.start, it.end) }
    }

    @Test
    fun freqTradeLabelsAndValues() {
        val text = "*Exchange:* `hyperliquid`"
        assertEquals("Exchange: hyperliquid", parseNotificationMarkdown(text).text)
        assertEquals(listOf("Exchange:"), boldRuns(text))
        assertEquals(listOf("hyperliquid"), codeRuns(text))
    }

    @Test
    fun doubleAsterisksAreBoldWithNoStrays() {
        val text = "**Buy** BTC/USDT"
        assertEquals("Buy BTC/USDT", parseNotificationMarkdown(text).text)
        assertEquals(listOf("Buy"), boldRuns(text))
    }

    @Test
    fun singleAndDoubleTogether() {
        val text = "*Entry* **Exit** `x`"
        assertEquals("Entry Exit x", parseNotificationMarkdown(text).text)
        assertEquals(listOf("Entry", "Exit"), boldRuns(text))
        assertEquals(listOf("x"), codeRuns(text))
    }
}
