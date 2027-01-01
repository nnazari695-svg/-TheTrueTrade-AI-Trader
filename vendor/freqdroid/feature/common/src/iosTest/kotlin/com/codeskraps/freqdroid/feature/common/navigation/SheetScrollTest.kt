package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.UserInput
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** Drags on a Compose list in a native sheet: which move the sheet and which the list. */
class SheetScrollTest {
    private var expanded = false
    private var ups = 0
    private var downs = 0
    private val scroll = SheetScroll(40f, { expanded }, { ups++ }, { downs++ })

    /** One drag event; the list takes [listTakes] of it. */
    private fun drag(y: Float, listTakes: Float = 0f) {
        val used = scroll.onPreScroll(Offset(0f, y), UserInput)
        val left = y - used.y
        val taken = if (left == 0f) 0f else listTakes
        scroll.onPostScroll(Offset(0f, taken), Offset(0f, left - taken), UserInput)
    }

    private fun lift() = runBlocking { scroll.onPreFling(Velocity.Zero) }

    @Test
    fun aDragUpExpandsOnceAndTheListStaysPut() {
        assertEquals(Offset(0f, -10f), scroll.onPreScroll(Offset(0f, -10f), UserInput))
        assertEquals(Offset(0f, -30f), scroll.onPreScroll(Offset(0f, -30f), UserInput))
        assertEquals(1, ups)
    }

    @Test
    fun aDragUpOnAnExpandedSheetScrollsTheList() {
        expanded = true
        assertEquals(Offset.Zero, scroll.onPreScroll(Offset(0f, -30f), UserInput))
        assertEquals(0, ups)
    }

    @Test
    fun aPullFromTheListsTopStepsDownOncePerDrag() {
        expanded = true
        repeat(10) { drag(15f) }
        assertEquals(1, downs)
        lift()
        repeat(10) { drag(15f) }
        assertEquals(2, downs)
    }

    @Test
    fun scrollingBackToTheTopDoesNotCloseTheSheet() {
        expanded = true
        drag(30f, listTakes = 30f)
        repeat(10) { drag(30f) }
        assertEquals(0, downs)
    }
}
