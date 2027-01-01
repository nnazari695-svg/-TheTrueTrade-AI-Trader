package com.codeskraps.freqdroid.feature.dashboard.tradeslog

import kotlin.test.Test
import kotlin.test.assertEquals

class TradesLogWindowTest {

    @Test
    fun aPhoneFitsAbout40() = assertEquals(40, initialTradeCount(320f))

    @Test
    fun neverMoreThanFreqUIs50() = assertEquals(50, initialTradeCount(1200f))

    @Test
    fun neverFewerThan10() = assertEquals(10, initialTradeCount(40f))

    @Test
    fun firstLoadShowsTheLatest() =
        assertEquals(160 to 199, tradesLogWindow(0, 0, 0, newSize = 200, visible = 40, fresh = true))

    @Test
    fun fewerTradesThanFitShowsThemAll() =
        assertEquals(0 to 11, tradesLogWindow(0, 0, 0, newSize = 12, visible = 40, fresh = true))

    @Test
    fun anotherScopeStartsAfresh() =
        assertEquals(60 to 99, tradesLogWindow(5, 20, 200, newSize = 100, visible = 40, fresh = true))

    @Test
    fun aWindowOnTheLatestFollowsNewTrades() =
        // 30 wide at the end of 200; two trades close: still 30 wide, at the end of 202.
        assertEquals(171 to 201, tradesLogWindow(169, 199, 200, newSize = 202, visible = 40, fresh = false))

    @Test
    fun anOlderWindowStaysPut() =
        assertEquals(50 to 80, tradesLogWindow(50, 80, 200, newSize = 202, visible = 40, fresh = false))

    @Test
    fun noTrades() = assertEquals(0 to 0, tradesLogWindow(10, 20, 50, newSize = 0, visible = 40, fresh = false))
}
