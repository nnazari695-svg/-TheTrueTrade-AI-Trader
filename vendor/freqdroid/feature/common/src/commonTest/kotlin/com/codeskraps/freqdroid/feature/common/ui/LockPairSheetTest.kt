package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class LockPairSheetTest {

    private val whitelist = listOf("BTC/USDT", "ETH/USDT", "ETH/BTC", "SOL/USDT")

    @Test
    fun blankQueryOffersTheFirstPairs() {
        assertEquals(listOf("BTC/USDT", "ETH/USDT"), lockPairSuggestions(whitelist, " ", limit = 2))
    }

    @Test
    fun matchesAnywhereIgnoringCase() {
        assertEquals(listOf("ETH/USDT", "ETH/BTC"), lockPairSuggestions(whitelist, "eth"))
        assertEquals(listOf("BTC/USDT", "ETH/BTC"), lockPairSuggestions(whitelist, "btc"))
    }

    @Test
    fun anExactMatchIsNotSuggestedAgain() {
        assertEquals(emptyList(), lockPairSuggestions(whitelist, "sol/usdt"))
    }

    @Test
    fun durationsAreAscending() {
        assertEquals(LockDuration.entries.sortedBy { it.ms }, LockDuration.entries)
    }
}
