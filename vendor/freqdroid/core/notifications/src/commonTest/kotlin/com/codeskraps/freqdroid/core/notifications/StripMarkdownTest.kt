package com.codeskraps.freqdroid.core.notifications

import kotlin.test.Test
import kotlin.test.assertEquals

class StripMarkdownTest {

    @Test
    fun freqTradeLabelsAndValues() {
        assertEquals("Exchange: hyperliquid", stripMarkdown("*Exchange:* `hyperliquid`"))
    }

    @Test
    fun doubleAsterisksLeaveNoStrays() {
        assertEquals("Buy BTC/USDT", stripMarkdown("**Buy** BTC/USDT"))
    }

    @Test
    fun singleAndDoubleTogether() {
        assertEquals("Entry Exit", stripMarkdown("*Entry* **Exit**"))
    }

    @Test
    fun plainTextIsUnchanged() {
        assertEquals("Profit: 1.5% (#42)", stripMarkdown("Profit: 1.5% (#42)"))
    }
}
