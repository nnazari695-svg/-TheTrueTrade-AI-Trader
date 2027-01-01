package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ThinnedWalletTest {

    private fun points(n: Int, of: (Int) -> Double) = List(n) { WalletPoint(it.toLong(), of(it)) }

    @Test
    fun aShortCurveStaysAsItIs() {
        val short = points(10) { it.toDouble() }
        assertSame(short, short.thinned(10))
    }

    @Test
    fun aLongOneKeepsItsEndsPeaksAndDropsInOrder() {
        val long = points(10_000) { if (it == 4321) 500.0 else if (it == 7777) -500.0 else (it % 7).toDouble() }
        val thin = long.thinned(100)
        assertTrue(thin.size <= 100, "${thin.size}")
        assertEquals(long.first(), thin.first())
        assertEquals(long.last(), thin.last())
        assertTrue(long[4321] in thin && long[7777] in thin)
        assertEquals(thin.sortedBy { it.timestampMs }.distinct(), thin)
    }
}
