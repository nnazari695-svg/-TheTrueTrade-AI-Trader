package com.codeskraps.freqdroid.feature.common.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RangeTimelineTest {

    // A quiet stretch between 20 and 100.
    private val times = listOf(0L, 10L, 20L, 100L, 110L, 120L)

    @Test
    fun theNearestIndex() {
        assertEquals(0, nearestIndex(times, -5L))
        assertEquals(2, nearestIndex(times, 50L))
        assertEquals(3, nearestIndex(times, 70L))
        assertEquals(2, nearestIndex(times, 60L)) // a tie: the earlier
        assertEquals(5, nearestIndex(times, 500L))
    }

    @Test
    fun aGripGoesToTheNearestMomentAndKeepsAStep() {
        assertEquals(3 to 5, draggedWindow(times, DragTarget.LEFT, 0, 5, 75L))
        assertEquals(4 to 5, draggedWindow(times, DragTarget.LEFT, 0, 5, 1_000L))
        assertEquals(0 to 2, draggedWindow(times, DragTarget.RIGHT, 0, 5, -90L))
        assertEquals(0 to 1, draggedWindow(times, DragTarget.RIGHT, 0, 5, -1_000L))
    }

    @Test
    fun theWindowMovesByTimeAsFarAsTheHistoryGoes() {
        // 0..20 moved 90 later: 90..110, the indices nearest them.
        assertEquals(3 to 4, draggedWindow(times, DragTarget.MIDDLE, 0, 2, 90L))
        // Past the end it stops there: 100..120.
        assertEquals(3 to 5, draggedWindow(times, DragTarget.MIDDLE, 0, 2, 1_000L))
        // Into the gap the edges meet: still a step apart.
        assertEquals(2 to 3, draggedWindow(times, DragTarget.MIDDLE, 0, 1, 45L))
    }

    @Test
    fun nothingMovedIsNull() {
        assertNull(draggedWindow(times, DragTarget.LEFT, 0, 5, 2L))
        assertNull(draggedWindow(times, DragTarget.NONE, 0, 5, 50L))
    }

    @Test
    fun columnsCarryTheValueAcrossAGap() {
        val cols = timeColumns(listOf(0.0, 1.0, 3.0), listOf(0L, 10L, 100L), 10)
        assertEquals(10, cols.size)
        assertEquals(0.0..1.0, cols[1])
        // Flat at 1 until the last value, which steps up from it.
        assertEquals(1.0..1.0, cols[5])
        assertEquals(1.0..3.0, cols[9])
    }
}
