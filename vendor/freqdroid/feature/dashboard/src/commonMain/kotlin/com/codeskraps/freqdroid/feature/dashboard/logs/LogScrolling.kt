package com.codeskraps.freqdroid.feature.dashboard.logs

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.util.WheelDeltaPerNotch
import kotlin.math.roundToInt

/** Lines a mouse wheel's notch scrolls, as most editors and terminals do. */
internal const val LinesPerNotch = 3

/** How far a wheel or trackpad [delta] (in `scrollDelta`'s units) scrolls, in pixels. */
internal fun wheelScrollPx(delta: Float, linePx: Float, perNotch: Float = WheelDeltaPerNotch): Float =
    delta / perNotch * linePx * LinesPerNotch

/**
 * A scrollbar's thumb on a [track] of pixels for [viewport] of [content] scrolled to [offset]:
 * where it starts and how long it is, never shorter than [minLength]. Null when it all fits.
 */
internal fun scrollbarThumb(viewport: Float, content: Float, offset: Float, track: Float, minLength: Float): Pair<Float, Float>? {
    if (content <= viewport || track <= 0f || viewport <= 0f) return null
    val length = (track * viewport / content).coerceIn(minLength.coerceAtMost(track), track)
    val start = (track - length) * (offset / (content - viewport)).coerceIn(0f, 1f)
    return start to length
}

/**
 * The mouse wheel and the trackpad: up and down scroll [vertical], sideways (or Shift with the
 * wheel) scroll [horizontal], [linePx] times [LinesPerNotch] a notch. The list's own scrolling is
 * off for the touch pan ([panBoth]), which the wheel never reaches. [onScrolled] runs after each.
 */
internal fun Modifier.wheelScroll(
    horizontal: ScrollableState,
    vertical: ScrollableState,
    linePx: Float,
    onScrolled: () -> Unit,
): Modifier = pointerInput(horizontal, vertical, linePx) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type != PointerEventType.Scroll) continue
            val change = event.changes.firstOrNull() ?: continue
            val delta = change.scrollDelta
            val sideways = event.keyboardModifiers.isShiftPressed && delta.x == 0f
            val dx = if (sideways) delta.y else delta.x
            val dy = if (sideways) 0f else delta.y
            if (dx != 0f) horizontal.dispatchRawDelta(wheelScrollPx(dx, linePx))
            if (dy != 0f) vertical.dispatchRawDelta(wheelScrollPx(dy, linePx))
            change.consume()
            onScrolled()
        }
    }
}

/**
 * The keyboard, once the logs have focus (a click on them, or opening them on a desktop):
 * arrows a line or [columnPx] sideways, Page Up and Down a screen, Home and End (or ⌘/Ctrl with
 * ↑ and ↓) the oldest and newest line.
 */
internal fun Modifier.logKeys(
    horizontal: ScrollState,
    list: LazyListState,
    linePx: Float,
    columnPx: Float,
    onScrolled: () -> Unit,
    onEnd: () -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val page = (list.layoutInfo.viewportSize.height - linePx * 2).coerceAtLeast(linePx)
    val jump = e.isMetaPressed || e.isCtrlPressed
    when (e.key) {
        Key.DirectionUp -> if (jump) list.requestScrollToItem(0) else list.dispatchRawDelta(-linePx)
        Key.DirectionDown -> if (jump) onEnd() else list.dispatchRawDelta(linePx)
        Key.PageUp -> list.dispatchRawDelta(-page)
        Key.PageDown, Key.Spacebar -> list.dispatchRawDelta(page)
        Key.MoveHome -> list.requestScrollToItem(0)
        Key.MoveEnd -> onEnd()
        Key.DirectionLeft -> horizontal.dispatchRawDelta(if (jump) -Float.MAX_VALUE else -columnPx)
        Key.DirectionRight -> horizontal.dispatchRawDelta(if (jump) Float.MAX_VALUE else columnPx)
        else -> return@onPreviewKeyEvent false
    }
    onScrolled()
    true
}

private val ScrollbarThickness = 8.dp
private val ScrollbarHoverThickness = 12.dp
private val ScrollbarMinThumb = 32.dp
private val ScrollbarInset = 2.dp

/**
 * Thin scrollbars on the logs' right and bottom edges: where in the logs the view is, and a
 * thumb to drag (with a mouse, or a finger) through thousands of lines at once. They show only
 * when there's more to scroll that way; [bottomInset] keeps the lower one above a floating bar.
 */
@Composable
internal fun BoxScope.LogScrollbars(
    horizontal: ScrollState,
    list: LazyListState,
    bottomInset: Dp,
    onScrolled: () -> Unit,
) {
    val scrolled by rememberUpdatedState(onScrolled)
    // The list's height estimated from the lines on screen: a traceback's lines are taller.
    val vertical by remember(list) {
        derivedStateOf {
            val info = list.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf null
            val avg = visible.sumOf { it.size }.toFloat() / visible.size
            val padding = (info.beforeContentPadding + info.afterContentPadding).toFloat()
            Triple(
                info.viewportSize.height.toFloat(),
                avg * info.totalItemsCount + padding,
                avg * list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset,
            )
        }
    }
    BoxWithConstraints(Modifier.matchParentSize().padding(bottom = bottomInset)) {
        val density = LocalDensity.current
        val minThumb = with(density) { ScrollbarMinThumb.toPx() }
        val bothTrack = with(density) { (ScrollbarHoverThickness + ScrollbarInset).toPx() }
        val trackHeight = constraints.maxHeight - bothTrack
        val trackWidth = constraints.maxWidth - bothTrack

        vertical?.let { (viewport, content, offset) ->
            scrollbarThumb(viewport, content, offset, trackHeight, minThumb)?.let { (start, length) ->
                Thumb(
                    vertical = true,
                    start = start,
                    length = length,
                    onDrag = { px ->
                        list.dispatchRawDelta(px * content / trackHeight)
                        scrolled()
                    },
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
        }
        val viewportWidth = constraints.maxWidth.toFloat()
        scrollbarThumb(viewportWidth, viewportWidth + horizontal.maxValue, horizontal.value.toFloat(), trackWidth, minThumb)
            ?.let { (start, length) ->
                Thumb(
                    vertical = false,
                    start = start,
                    length = length,
                    onDrag = { px ->
                        horizontal.dispatchRawDelta(px * (viewportWidth + horizontal.maxValue) / trackWidth)
                    },
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
    }
}

/** One thumb: thicker and lighter under the mouse, and draggable along its track. */
@Composable
private fun Thumb(vertical: Boolean, start: Float, length: Float, onDrag: (Float) -> Unit, modifier: Modifier) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val drag by rememberUpdatedState(onDrag)
    val thickness = if (hovered) ScrollbarHoverThickness else ScrollbarThickness
    val lengthDp = with(LocalDensity.current) { length.toDp() }
    Box(
        modifier
            .offset { if (vertical) IntOffset(0, start.roundToInt()) else IntOffset(start.roundToInt(), 0) }
            .padding(ScrollbarInset)
            .then(if (vertical) Modifier.width(thickness).height(lengthDp) else Modifier.height(thickness).width(lengthDp))
            .hoverable(hover)
            .pointerInput(vertical) {
                detectDragGestures { change, amount ->
                    change.consume()
                    drag(if (vertical) amount.y else amount.x)
                }
            }
            .background(Color.White.copy(alpha = if (hovered) 0.45f else 0.25f), RoundedCornerShape(50))
    )
}
