package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotWorkspaceSplitTest {

    @Test
    fun theNarrowestWorkspacesSummaryIsFixedWhateverWasSaved() {
        assertEquals(PaneSplit(340.dp, null), workspaceSummarySplit(BotWorkspaceMinWidth, besideDetail = false, saved = 300.dp))
        assertEquals(
            PaneSplit(340.dp, null),
            workspaceSummarySplit(BotWorkspaceMinWidthBesideDetail, besideDetail = true, saved = 500.dp)
        )
    }

    @Test
    fun theSummaryIsDraggableFromTheWidthThatLeavesItRoomToMove() {
        // 300 + 80 to move + the divider + the chart's 560.
        assertNull(workspaceSummarySplit(940.dp, besideDetail = false, saved = null).range)
        val split = workspaceSummarySplit(941.dp, besideDetail = false, saved = null)
        assertEquals(340.dp, split.size)
        assertEquals(300.dp, split.range?.start)
        assertEquals(380.dp, split.range?.endInclusive)
    }

    @Test
    fun theSummaryNeverTakesTheChartsNarrowest() {
        for (width in 901..2000) {
            val split = workspaceSummarySplit(width.dp, besideDetail = false, saved = 5000.dp)
            assertTrue(width.dp - 1.dp - split.size >= BotWorkspaceMinChartWidth, "at $width")
        }
        for (width in 741..2000) {
            val split = workspaceSummarySplit(width.dp, besideDetail = true, saved = 5000.dp)
            assertTrue(width.dp - 1.dp - split.size >= BotWorkspaceMinChartWidthBesideDetail, "at $width")
        }
    }

    @Test
    fun aWideWindowCapsTheSummary() {
        assertEquals(520.dp, workspaceSummarySplit(2500.dp, besideDetail = false, saved = 900.dp).size)
        assertEquals(300.dp, workspaceSummarySplit(2500.dp, besideDetail = false, saved = 10.dp).size)
    }

    @Test
    fun aLowWindowsChartIsFixedAtItsDefault() {
        // A phone on its side, or a short browser window: 260 + 80 to move + the divider + 220.
        assertNull(workspaceChartSplit(560.dp, savedShare = 0.9f).range)
        assertEquals(workspaceChartSplit(560.dp, savedShare = null), workspaceChartSplit(560.dp, savedShare = 0.9f))
        assertNotNull(workspaceChartSplit(561.dp, savedShare = null).range)
        assertTrue(workspaceChartSplit(20.dp, savedShare = null).size >= 0.dp)
    }

    @Test
    fun theDefaultChartHeightIsTheOneBeforeDragging() {
        for (height in 561..2000) {
            val split = workspaceChartSplit(height.dp, savedShare = null)
            assertEquals((height - 57) * 0.58f, split.size.value, 0.01f, "at $height")
        }
    }

    @Test
    fun theChartKeepsItsPartOfTheHeightWithinItsLimits() {
        assertEquals(500.dp, workspaceChartSplit(1000.dp, savedShare = 0.5f).size)
        assertEquals(400.dp, workspaceChartSplit(800.dp, savedShare = 0.5f).size)
        assertEquals(260.dp, workspaceChartSplit(1000.dp, savedShare = 0.1f).size)
        assertEquals(779.dp, workspaceChartSplit(1000.dp, savedShare = 0.95f).size)
    }
}
