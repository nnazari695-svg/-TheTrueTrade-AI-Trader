package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ColumnSamplingTest {

    @Test
    fun fewerValuesThanColumnsKeepsEachOne() {
        val cols = columnRanges(listOf(1.0, -2.0, 3.0), columns = 10)
        assertEquals(listOf(ColumnRange(0, 0, 1.0, 1.0), ColumnRange(1, 1, -2.0, -2.0), ColumnRange(2, 2, 3.0, 3.0)), cols)
    }

    @Test
    fun manyValuesKeepTheirExtremes() {
        // 5,000 small trades with one big win and one big loss: both survive in 300 columns.
        val values = MutableList(5000) { if (it % 2 == 0) 0.1 else -0.1 }
        values[1234] = 9.0
        values[4321] = -7.0
        val cols = columnRanges(values, columns = 300)
        assertEquals(300, cols.size)
        assertEquals(9.0, cols.maxOf { it.max })
        assertEquals(-7.0, cols.minOf { it.min })
    }

    @Test
    fun everyValueInExactlyOneColumn() {
        val cols = columnRanges(List(1001) { it.toDouble() }, columns = 7)
        assertEquals(0, cols.first().first)
        assertEquals(1000, cols.last().last)
        cols.zipWithNext().forEach { (a, b) -> assertEquals(a.last + 1, b.first) }
        assertTrue(cols.all { it.last >= it.first })
    }

    @Test
    fun aWindowOfTheValues() {
        val cols = columnRanges(List(100) { it.toDouble() }, columns = 5, from = 10, to = 29)
        assertEquals(10, cols.first().first)
        assertEquals(29, cols.last().last)
        assertEquals(10.0, cols.first().min)
        assertEquals(29.0, cols.last().max)
    }

    @Test
    fun nothingToDraw() {
        assertEquals(emptyList(), columnRanges(emptyList(), 10))
        assertEquals(emptyList(), columnRanges(listOf(1.0), 0))
    }
}
