package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** How wide the strip over the divider is that takes the drag. */
private val HandleThickness = 24.dp

/** The mouse's cursor over a divider that moves along [orientation]; the plain one where there's none. */
internal expect fun resizePointerIcon(orientation: Orientation): PointerIcon

/**
 * [first] and [second] with a divider between them, side by side ([Orientation.Horizontal]) or
 * one over the other. [split] says, for the room there is, how large [first] is and how far the
 * divider can be dragged; where it can, it has a grip, as the chart's subplots do.
 *
 * [onResize] gets [first]'s size and the room when a drag ends, or null for the size after a
 * double tap, which is back to the default. [label] names the divider for screen readers.
 */
@Composable
fun ResizablePanes(
    orientation: Orientation,
    split: (room: Dp) -> PaneSplit,
    onResize: (size: Dp?, room: Dp) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit
) {
    val sideBySide = orientation == Orientation.Horizontal
    val dividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    BoxWithConstraints(modifier) {
        val room = if (sideBySide) maxWidth else maxHeight
        val current = split(room)
        val range = current.range
        // Where the finger has the divider, past the range too: it comes back when the finger does.
        // Kept after the drag until the saved size arrives as [current], or it would jump back for a frame.
        var dragged by remember(current.size) { mutableStateOf<Dp?>(null) }
        val size = dragged?.takeIf { range != null }?.coerceIn(range!!) ?: current.size

        if (sideBySide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(size).fillMaxHeight()) { first() }
                VerticalDivider(color = dividerColor)
                Box(Modifier.weight(1f).fillMaxHeight()) { second() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.height(size).fillMaxWidth()) { first() }
                HorizontalDivider(color = dividerColor)
                Box(Modifier.weight(1f).fillMaxWidth()) { second() }
            }
        }

        if (range != null) {
            val start = size + 0.5.dp - HandleThickness / 2
            DividerHandle(
                orientation = orientation,
                size = size,
                range = range,
                label = label,
                onDragStart = { dragged = size },
                onDrag = { delta -> dragged = (dragged ?: size) + delta },
                onDragEnd = {
                    dragged?.coerceIn(range)?.let {
                        dragged = it
                        onResize(it, room)
                    }
                },
                onSet = {
                    dragged = null
                    onResize(it, room)
                },
                modifier = if (sideBySide) Modifier.offset(x = start).width(HandleThickness).fillMaxHeight()
                else Modifier.offset(y = start).height(HandleThickness).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DividerHandle(
    orientation: Orientation,
    size: Dp,
    range: ClosedRange<Dp>,
    label: String,
    onDragStart: () -> Unit,
    onDrag: (Dp) -> Unit,
    onDragEnd: () -> Unit,
    onSet: (Dp?) -> Unit,
    modifier: Modifier
) {
    val density = LocalDensity.current
    val sideBySide = orientation == Orientation.Horizontal
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val currentOnSet by rememberUpdatedState(onSet)
    Box(
        modifier = modifier
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(size.value, range.start.value..range.endInclusive.value)
                setProgress { target ->
                    currentOnSet(target.dp.coerceIn(range))
                    true
                }
            }
            .hoverable(interactions)
            .pointerHoverIcon(remember(orientation) { resizePointerIcon(orientation) })
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { currentOnSet(null) }) }
            .draggable(
                state = rememberDraggableState { delta -> onDrag(with(density) { delta.toDp() }) },
                orientation = orientation,
                reverseDirection = sideBySide && LocalLayoutDirection.current == LayoutDirection.Rtl,
                onDragStarted = {
                    dragging = true
                    onDragStart()
                },
                onDragStopped = {
                    dragging = false
                    onDragEnd()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier
                .size(width = if (sideBySide) 3.dp else 28.dp, height = if (sideBySide) 28.dp else 3.dp)
                .background(
                    if (dragging || hovered) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f),
                    CircleShape
                )
        )
    }
}
