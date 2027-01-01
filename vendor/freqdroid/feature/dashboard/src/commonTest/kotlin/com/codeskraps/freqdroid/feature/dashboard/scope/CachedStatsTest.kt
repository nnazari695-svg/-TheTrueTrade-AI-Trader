package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.model.Bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CachedStatsTest {

    private val a = Bot(id = 1, name = "A", apiUrl = "", username = "", password = "")
    private val b = Bot(id = 2, name = "B", apiUrl = "", username = "", password = "")

    @Test
    fun aFailedFetchKeepsTheCachedValues() {
        // Woken without network: both bots fail, the cache still has the last numbers.
        val page = cachedStats(null, listOf(a to 1.0, b to 2.0), StatsAttempt(null, failed = 2, total = 2, message = "timeout"))
        assertEquals(listOf(a to 1.0, b to 2.0), page.perBot)
        assertFalse(page.isLoading)
        assertNull(page.error)
    }

    @Test
    fun aBotWithoutAValueYetIsLeftOut() {
        val page = cachedStats(null, listOf(a to 1.0, b to null), null)
        assertEquals(listOf(a to 1.0), page.perBot)
        assertEquals(listOf(a, b), page.bots)
    }

    @Test
    fun nothingCachedLoadsUntilAFetchEnds() {
        assertTrue(cachedStats<Double>(null, listOf(a to null), null).isLoading)
    }

    @Test
    fun nothingCachedAndEveryBotFailedSaysWhy() {
        val page = cachedStats<Double>(null, listOf(a to null), StatsAttempt(null, 1, 1, "timeout"))
        assertFalse(page.isLoading)
        assertEquals("timeout", page.error)
    }

    @Test
    fun anotherScopesFetchDoesntCount() {
        // The fetch that finished was for All; the page is now on bot A.
        assertTrue(cachedStats<Double>(1, listOf(a to null), StatsAttempt(null, 1, 1, "timeout")).isLoading)
    }

    @Test
    fun noBotsInScope() {
        val page = cachedStats<Double>(null, emptyList(), null)
        assertFalse(page.isLoading)
        assertTrue(page.perBot.isEmpty())
    }
}
