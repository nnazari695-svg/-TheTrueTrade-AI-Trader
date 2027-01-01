package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PendingOrderLinesTest {

    @Test
    fun eachOrderIsALineNamedByItsSideAndTag() {
        val lines = pendingOrderLines(
            listOf(
                PendingOrderLevel(price = 95.0, isEntry = true, label = "dip"),
                PendingOrderLevel(price = 110.0, isEntry = false)
            )
        )
        assertEquals(listOf(95.0, 110.0), lines.map { it.price })
        assertEquals(listOf("Limit dip", "Exit"), lines.map { it.label })
    }

    @Test
    fun aShortsOrderTakesTheShortColour() {
        val (long, short) = pendingOrderLines(
            listOf(
                PendingOrderLevel(price = 95.0, isEntry = true),
                PendingOrderLevel(price = 105.0, isEntry = true, isShort = true)
            )
        )
        assertNotEquals(long.color, short.color)
    }
}
