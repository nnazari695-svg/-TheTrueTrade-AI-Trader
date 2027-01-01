package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [TabChipRow] and [TabPager] together, as the Bot screen and Stats use them. */
@OptIn(ExperimentalTestApi::class)
class TabPagerTest {

    /**
     * Chips wider than the row, as on an iPhone. A tap on a chip scrolled the row to it, and a
     * second tap during that scroll only stopped the scroll (a press on a scrolling list does
     * that): the second chip wasn't selected.
     */
    @Test
    fun quickSecondTapOnAChipSelectsIt() = runComposeUiTest {
        var selected by mutableIntStateOf(0)
        setContent {
            Column(Modifier.size(300.dp, 600.dp)) {
                TabChipRow(labels = LABELS, selectedIndex = selected, onSelect = { selected = it })
                TabPager(pageCount = LABELS.size, selectedIndex = selected, onPageChange = { selected = it }) {
                    Text("page $it")
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        onNodeWithText("Closed Trades").performClick()
        repeat(3) { mainClock.advanceTimeByFrame() }
        onNodeWithText("Open Orders").performClick()
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(1, selected)
        onNodeWithText("page 1").assertLeftPositionInRootIsEqualTo(0.dp)
    }

    /** Selections a few frames apart: the pager always ends on the selected tab. */
    @Test
    fun pagerEndsOnTheSelectedTabAfterQuickChanges() = runComposeUiTest {
        var selected by mutableIntStateOf(0)
        setContent {
            Box(Modifier.size(300.dp, 400.dp)) {
                TabPager(pageCount = LABELS.size, selectedIndex = selected, onPageChange = { selected = it }) {
                    Text("page $it")
                }
            }
        }
        val random = Random(42)
        repeat(100) {
            mainClock.autoAdvance = false
            repeat(random.nextInt(1, 5)) {
                selected = random.nextInt(LABELS.size)
                Snapshot.sendApplyNotifications()
                repeat(random.nextInt(0, 25)) { mainClock.advanceTimeByFrame() }
            }
            mainClock.autoAdvance = true
            waitForIdle()
            onNodeWithText("page $selected").assertLeftPositionInRootIsEqualTo(0.dp)
        }
    }

    /**
     * A pane that closes has no width for a moment: every copy of a wrapping pager's pages fitted
     * in it, and building them all ran the web app out of memory.
     */
    @Test
    fun aPagerWithoutWidthDoesntBuildItsPages() = runComposeUiTest {
        var width by mutableIntStateOf(300)
        var built = 0
        setContent {
            Box(Modifier.size(width.dp, 400.dp)) {
                TabPager(pageCount = LABELS.size, selectedIndex = 3, onPageChange = {}, beyondViewportPageCount = 0, wrap = true) {
                    remember { built++ }
                    Text("page $it")
                }
            }
        }
        waitForIdle()
        width = 0
        waitForIdle()
        assertTrue(built <= 3, "$built pages built")
        width = 200
        waitForIdle()
        onNodeWithText("page 3").assertLeftPositionInRootIsEqualTo(0.dp)
    }

    private companion object {
        val LABELS = listOf("Positions", "Open Orders", "Fills", "Closed Trades", "Pairs")
    }
}
