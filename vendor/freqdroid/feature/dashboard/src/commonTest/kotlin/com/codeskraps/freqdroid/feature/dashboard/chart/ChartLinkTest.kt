package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class ChartLinkTest {

    private var edge: Long? = 1_000L
    private val ends = mutableListOf<Long>()
    private val shown = mutableListOf<LongRange>()
    private var trade: LongRange? = null
    private val link = ChartLink({ edge }, { ends += it }, { shown += it }, { trade })

    @Test
    fun theSecondFollowsTheFirst() {
        link.firstShows(500L..900L)
        assertEquals(500L..900L, link.marked)
        assertEquals(listOf(500L..900L), shown)
        // On other candles, or in its other place.
        link.secondOpened()
        assertEquals(2, shown.size)
        assertEquals(emptyList(), ends)
    }

    @Test
    fun thePickedTradeStaysInViewOnFinerCandles() {
        trade = 450L..600L
        link.firstShows(500L..900L)
        // All of it where it fits, and then the trade, no further than what the first shows.
        assertEquals(listOf(500L..900L, 500L..600L), shown)
        assertEquals(500L..600L, link.wanted)
        // Panned away from the trade, it's the first's place that counts.
        link.firstShows(700L..1_100L)
        assertEquals(700L..1_100L, shown.last())
        assertEquals(700L..1_100L, link.wanted)
    }

    @Test
    fun draggingTheSecondTakesTheFirstAlong() {
        link.secondMoved(0L..5_000L, -300L..4_700L)
        // Where the first got to is told back: the second stays where the user has it.
        edge = 700L
        link.firstShows(300L..700L)
        link.secondMoved(-300L..4_700L, -400L..4_600L)
        assertEquals(listOf(700L, 600L), ends)
        assertEquals(emptyList(), shown)
        assertEquals(300L..700L, link.marked)
        // Until the user takes the first.
        link.firstMoved()
        link.firstShows(200L..600L)
        assertEquals(listOf(200L..600L), shown)
    }

    @Test
    fun theFirstComesBackWhenTheDragDoes() {
        // Past its oldest candle: its edge stays at 800.
        link.secondMoved(0L..5_000L, -900L..4_100L)
        edge = 800L
        link.secondMoved(-900L..4_100L, -100L..4_900L)
        assertEquals(listOf(100L, 900L), ends)
    }

    @Test
    fun zoomingTheSecondLeavesTheFirst() {
        link.secondMoved(0L..5_000L, 100L..4_900L)
        link.secondMoved(100L..4_900L, 100L..4_000L)
        assertEquals(emptyList(), ends)
        assertNull(link.pulledTo)
    }

    @Test
    fun aJumpGoesOnToWhereItWasDragged() {
        link.secondMoved(0L..5_000L, -900L..4_100L)
        link.jumpFirst { 7 }
        // Dragged on while it loads: nothing is left waiting for whichever chart opens, and it's held by then.
        edge = null
        link.secondMoved(-900L..4_100L, -950L..4_050L)
        link.jumpFirst { null }
        assertEquals(listOf(100L), ends)
        link.firstOpened(7)
        assertEquals(listOf(100L, 50L), ends)
        assertEquals(50L, link.pulledTo)
    }

    @Test
    fun aTradePickedDuringAJumpStays() {
        link.secondMoved(0L..5_000L, -900L..4_100L)
        link.jumpFirst { 7 }
        link.firstOpened(8)
        assertEquals(listOf(100L), ends)
        assertNull(link.pulledTo)
        // Nor does it open another of a bot's charts.
        link.secondMoved(0L..5_000L, -100L..4_900L)
        link.firstOpened(null)
        assertNull(link.pulledTo)
    }

    @Test
    fun theSecondCatchesUpWithItsCandles() {
        link.firstShows(500L..900L)
        link.secondSlid()
        assertEquals(listOf(500L..900L, 500L..900L), shown)
        // Where the user has it, it stays.
        link.secondMoved(0L..5_000L, -100L..4_900L)
        link.secondSlid()
        assertEquals(2, shown.size)
    }

    @Test
    fun aPhoneHasNoRoomForTwo() {
        assertEquals(emptyList(), secondCharts(900.dp, 330.dp, window = 412.dp))
        assertEquals(listOf(SecondChart.BESIDE), secondCharts(880.dp, 373.dp, window = 850.dp))
        assertEquals(listOf(SecondChart.BELOW), secondCharts(600.dp, 900.dp, window = 820.dp))
        assertEquals(listOf(SecondChart.BELOW, SecondChart.BESIDE), secondCharts(1_300.dp, 900.dp, window = 1_000.dp))
    }
}
