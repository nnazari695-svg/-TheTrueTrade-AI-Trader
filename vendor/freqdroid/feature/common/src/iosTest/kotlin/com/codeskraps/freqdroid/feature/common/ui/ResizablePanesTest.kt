package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import kotlin.test.Test
import kotlin.test.assertEquals

/** The divider between two panes: dragging it, its limits, and the double tap. */
@OptIn(ExperimentalTestApi::class)
class ResizablePanesTest {

    private var saved by mutableStateOf<Dp?>(null)
    private var room by mutableStateOf(400.dp)

    private fun ComposeUiTest.panes() = setContent {
        Box(Modifier.size(room, 200.dp)) {
            ResizablePanes(
                orientation = Orientation.Horizontal,
                split = { PaneSplit.of(min = 100.dp, max = it - 200.dp, default = 120.dp, saved = saved) },
                onResize = { size, _ -> saved = size },
                label = "divider",
                first = { Box(Modifier.fillMaxSize().testTag("first")) },
                second = { Box(Modifier.fillMaxSize()) }
            )
        }
    }

    private fun ComposeUiTest.firstWidth() = onNodeWithTag("first").getUnclippedBoundsInRoot().width.value

    private fun ComposeUiTest.drag(by: Dp) {
        onNodeWithContentDescription("divider").performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop * if (by > 0.dp) 1 else -1, 0f))
            repeat(10) { moveBy(Offset(by.toPx() / 10, 0f)) }
            up()
        }
        waitForIdle()
    }

    @Test
    fun draggingMovesTheDividerAndADoubleTapPutsItBack() = runComposeUiTest {
        panes()
        assertEquals(120f, firstWidth(), 1f)
        drag(50.dp)
        assertEquals(170f, firstWidth(), 2f)
        assertEquals(170f, saved!!.value, 2f)
        onNodeWithContentDescription("divider").performTouchInput { doubleClick() }
        waitForIdle()
        assertEquals(null, saved)
        assertEquals(120f, firstWidth(), 1f)
    }

    @Test
    fun itStopsAtItsLimitsAndCanBeDraggedBackFromThem() = runComposeUiTest {
        panes()
        drag(300.dp)
        assertEquals(200f, firstWidth(), 1f)
        drag((-40).dp)
        assertEquals(160f, firstWidth(), 2f)
        drag((-300).dp)
        assertEquals(100f, firstWidth(), 1f)
    }

    @Test
    fun withTooLittleRoomThereIsNoHandleAndTheSavedSizeComesBackLater() = runComposeUiTest {
        saved = 180.dp
        panes()
        assertEquals(180f, firstWidth(), 1f)
        room = 370.dp
        waitForIdle()
        onNodeWithContentDescription("divider").assertDoesNotExist()
        assertEquals(120f, firstWidth(), 1f)
        room = 400.dp
        waitForIdle()
        onNodeWithContentDescription("divider").assertExists()
        assertEquals(180f, firstWidth(), 1f)
    }
}
