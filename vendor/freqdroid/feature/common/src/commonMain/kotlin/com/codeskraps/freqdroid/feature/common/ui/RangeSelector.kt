package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How [RangeSelector] draws its history: a filled line, or a bar per value green or red by sign. */
enum class RangePreviewStyle { LINE, BARS }

/**
 * A navigator under a time-series chart, as FreqUI's: the whole history in small ([preview], one
 * value per index), the part outside the window [windowStart, windowEnd] (inclusive, in
 * 0 until [totalCount]) dimmed, and the window outlined with a grip on each edge. Drag a grip to
 * resize the window, drag inside it to move it. Renders nothing when [totalCount] <= 1.
 *
 * With [times] (when each index is, oldest first) it's spaced by time, as the chart above it: the
 * edges sit at their moments, a drag moves them by time to the nearest index ([draggedWindow]), and
 * a line [preview] stays flat between values ([timeColumns]). The window is still indices.
 *
 * Used by Stats' Cumulative (by time), Wallet and Trades log charts.
 */
@Composable
fun RangeSelector(
    totalCount: Int,
    windowStart: Int,
    windowEnd: Int,
    onWindowChange: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    preview: List<Double> = emptyList(),
    previewStyle: RangePreviewStyle = RangePreviewStyle.LINE,
    /** When each of the [totalCount] indices is, oldest first; null: one equal step each. */
    times: List<Long>? = null
) {
    if (totalCount <= 1) return
    val timed = times?.takeIf { it.size == totalCount && it.last() > it.first() }

    val scheme = MaterialTheme.colorScheme
    val trackColor = scheme.surfaceVariant
    val lineColor = scheme.onSurfaceVariant
    val windowColor = scheme.primary
    val scrimColor = scheme.surface

    val currentTotal by rememberUpdatedState(totalCount)
    val currentStart by rememberUpdatedState(windowStart)
    val currentEnd by rememberUpdatedState(windowEnd)
    val currentOnChange by rememberUpdatedState(onWindowChange)
    val currentTimes by rememberUpdatedState(timed)

    var accum by remember { mutableFloatStateOf(0f) }
    var dragTarget by remember { mutableStateOf(DragTarget.NONE) }

    Box(
        modifier = modifier.pointerInput(Unit) {
            val pad = HANDLE_HALF_WIDTH.toPx()
            fun trackW() = size.width - pad * 2f
            fun indexToX(index: Int): Float {
                val t = currentTimes ?: return pad + index.toFloat() / (currentTotal - 1).coerceAtLeast(1) * trackW()
                return pad + (t[index] - t.first()).toFloat() / (t.last() - t.first()) * trackW()
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()

                val grab = 20.dp.toPx()
                val startX = indexToX(currentStart)
                val endX = indexToX(currentEnd)
                val toStart = abs(down.position.x - startX)
                val toEnd = abs(down.position.x - endX)
                dragTarget = when {
                    // Both grips in reach (a narrow window): the nearer one.
                    toStart <= grab && toEnd <= grab -> if (toStart < toEnd) DragTarget.LEFT else DragTarget.RIGHT
                    toStart <= grab -> DragTarget.LEFT
                    toEnd <= grab -> DragTarget.RIGHT
                    down.position.x > startX && down.position.x < endX -> DragTarget.MIDDLE
                    else -> DragTarget.NONE
                }
                accum = 0f
                // A drag by time starts from the window as it was, the moved distance from here.
                val s0 = currentStart
                val e0 = currentEnd
                val downX = down.position.x

                do {
                    val event = awaitPointerEvent()
                    val drag = event.changes.firstOrNull() ?: break
                    if (!drag.pressed) break
                    drag.consume()

                    if (dragTarget == DragTarget.NONE) continue

                    val t = currentTimes
                    if (t != null) {
                        val msPerPx = (t.last() - t.first()).toDouble() / trackW().coerceAtLeast(1f)
                        val dt = ((drag.position.x - downX) * msPerPx).toLong()
                        draggedWindow(t, dragTarget, s0, e0, dt)?.let { (s, e) ->
                            if (s != currentStart || e != currentEnd) currentOnChange(s, e)
                        }
                        continue
                    }

                    val idxPerPx = (currentTotal - 1).toFloat() / trackW().coerceAtLeast(1f)
                    val dx = drag.position.x - drag.previousPosition.x
                    accum += dx * idxPerPx
                    val delta = accum.roundToInt()
                    if (delta == 0) continue
                    accum -= delta.toFloat()

                    val s = currentStart
                    val e = currentEnd
                    when (dragTarget) {
                        DragTarget.LEFT -> currentOnChange((s + delta).coerceIn(0, e - 1), e)
                        DragTarget.RIGHT -> currentOnChange(s, (e + delta).coerceIn(s + 1, currentTotal - 1))
                        DragTarget.MIDDLE -> {
                            val span = e - s
                            val newStart = (s + delta).coerceIn(0, currentTotal - 1 - span)
                            currentOnChange(newStart, newStart + span)
                        }
                        DragTarget.NONE -> {}
                    }
                } while (true)

                dragTarget = DragTarget.NONE
                accum = 0f
            }
        }
    ) {
        // The track and the history: their own layer, drawn again only when the history or the
        // size changes, not on every step of a drag.
        RangePreview(
            preview = preview,
            times = timed?.takeIf { previewStyle == RangePreviewStyle.LINE && preview.size == totalCount },
            style = previewStyle,
            trackColor = trackColor,
            lineColor = lineColor,
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = HANDLE_HALF_WIDTH)
                .clip(RoundedCornerShape(TRACK_CORNER))
        )
        Canvas(Modifier.matchParentSize()) {
            val pad = HANDLE_HALF_WIDTH.toPx()
            val trackLeft = pad
            val trackW = size.width - pad * 2f
            val trackH = size.height
            fun indexToX(index: Int) = if (timed == null) trackLeft + index.toFloat() / (totalCount - 1) * trackW
                else trackLeft + (timed[index] - timed.first()).toFloat() / (timed.last() - timed.first()) * trackW
            val startX = indexToX(windowStart)
            val endX = indexToX(windowEnd)

            // Outside the window: dimmed, inside the track's rounded corners.
            val corner = CornerRadius(TRACK_CORNER.toPx())
            clipPath(Path().apply { addRoundRect(RoundRect(trackLeft, 0f, trackLeft + trackW, trackH, corner)) }) {
                drawRect(scrimColor.copy(alpha = 0.6f), Offset(trackLeft, 0f), Size(startX - trackLeft, trackH))
                drawRect(scrimColor.copy(alpha = 0.6f), Offset(endX, 0f), Size(trackLeft + trackW - endX, trackH))
            }

            // The window: a tint, an outline and a grip on each edge.
            drawRect(windowColor.copy(alpha = 0.12f), Offset(startX, 0f), Size(endX - startX, trackH))
            drawRect(windowColor, Offset(startX, 0f), Size(endX - startX, trackH), style = Stroke(width = 1.5.dp.toPx()))
            drawGrip(startX, 0f, trackH, windowColor)
            drawGrip(endX, 0f, trackH, windowColor)
        }
    }
}

private val TRACK_CORNER = 8.dp

/**
 * The track with [preview] drawn in small. With more values than pixel columns they're sampled per
 * column ([columnRanges]): bars show each column's biggest win and biggest loss, the line a stroke
 * from its lowest to its highest value. Worked out once per history and size ([drawWithCache]).
 */
@Composable
private fun RangePreview(
    preview: List<Double>,
    /** When each value is: a line by time, a column per pixel ([timeColumns]). */
    times: List<Long>?,
    style: RangePreviewStyle,
    trackColor: Color,
    lineColor: Color,
    modifier: Modifier
) {
    Spacer(
        modifier.drawWithCache {
            val inset = 4.dp.toPx()
            val top = inset
            val height = size.height - inset * 2f
            val columns = size.width.toInt().coerceAtLeast(1)
            val ranges = if (times == null && preview.size >= 2) columnRanges(preview, columns) else emptyList()
            val timeRanges = if (times != null) timeColumns(preview, times, columns) else emptyList()
            val strokePx = 1.dp.toPx()
            onDrawBehind {
                drawRect(trackColor)
                if (timeRanges.isNotEmpty()) {
                    drawTimePreview(timeRanges, size.width, top, height, lineColor, strokePx)
                    return@onDrawBehind
                }
                if (ranges.isEmpty()) return@onDrawBehind
                drawPreview(ranges, preview.size, style, size.width, top, height, lineColor, strokePx)
            }
        }
    )
}

/** Half a grip's width, also the track's inset so the grips at either end stay whole. */
private val HANDLE_HALF_WIDTH = 7.dp

private fun DrawScope.drawPreview(
    ranges: List<ColumnRange>,
    count: Int,
    style: RangePreviewStyle,
    width: Float,
    top: Float,
    height: Float,
    lineColor: Color,
    strokePx: Float
) {
    val sampled = ranges.size < count
    // Where a value's slot starts: by index, so sampled and unsampled line up the same way.
    fun xOf(index: Int) = index.toFloat() / count * width
    when (style) {
        RangePreviewStyle.LINE -> {
            val lo = ranges.minOf { it.min }
            val span = (ranges.maxOf { it.max } - lo).takeIf { it > 0.0 } ?: 1.0
            fun y(v: Double) = top + height - ((v - lo) / span).toFloat() * height
            val bottom = top + height
            if (!sampled) {
                // A value per point: the line through them, filled below.
                fun x(i: Int) = i.toFloat() / (count - 1) * width
                val line = Path().apply {
                    moveTo(x(0), y(ranges[0].max))
                    for (i in 1 until ranges.size) lineTo(x(i), y(ranges[i].max))
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(x(ranges.lastIndex), bottom)
                    lineTo(x(0), bottom)
                    close()
                }
                drawPath(area, lineColor.copy(alpha = 0.18f))
                drawPath(line, lineColor.copy(alpha = 0.7f), style = Stroke(width = strokePx))
            } else {
                // A column per pixel: filled below its highest value, a stroke from low to high.
                for (r in ranges) {
                    val x = xOf(r.first)
                    val w = (xOf(r.last + 1) - x).coerceAtLeast(1f)
                    drawRect(lineColor.copy(alpha = 0.18f), Offset(x, y(r.max)), Size(w, bottom - y(r.max)))
                    drawRect(
                        lineColor.copy(alpha = 0.7f),
                        Offset(x, y(r.max)),
                        Size(w, (y(r.min) - y(r.max)).coerceAtLeast(strokePx))
                    )
                }
            }
        }
        RangePreviewStyle.BARS -> {
            // A baseline at 0 when the values cross it, as the chart above draws them.
            val lo = min(ranges.minOf { it.min }, 0.0)
            val hi = max(ranges.maxOf { it.max }, 0.0)
            val span = (hi - lo).takeIf { it > 0.0 } ?: 1.0
            fun y(v: Double) = top + height - ((v - lo) / span).toFloat() * height
            val zeroY = y(0.0)
            for (r in ranges) {
                val x = xOf(r.first)
                val slot = xOf(r.last + 1) - x
                // One trade: a bar with a gap either side; a column of many: the full column.
                val barW = if (sampled) slot.coerceAtLeast(1f) else (slot * 0.8f).coerceAtLeast(1f)
                val left = x + (slot - barW) / 2f
                if (r.max > 0.0 || (r.max == 0.0 && r.min == 0.0)) {
                    val yv = y(r.max)
                    drawRect(ColorProfit.copy(alpha = 0.6f), Offset(left, yv), Size(barW, (zeroY - yv).coerceAtLeast(1f)))
                }
                if (r.min < 0.0) {
                    val yv = y(r.min)
                    drawRect(ColorLoss.copy(alpha = 0.6f), Offset(left, zeroY), Size(barW, (yv - zeroY).coerceAtLeast(1f)))
                }
            }
        }
    }
}

/** A line preview by time: a column per pixel, filled below its highest value, a stroke from low to high. */
private fun DrawScope.drawTimePreview(
    columns: List<ClosedFloatingPointRange<Double>>,
    width: Float,
    top: Float,
    height: Float,
    lineColor: Color,
    strokePx: Float
) {
    val lo = columns.minOf { it.start }
    val span = (columns.maxOf { it.endInclusive } - lo).takeIf { it > 0.0 } ?: 1.0
    fun y(v: Double) = top + height - ((v - lo) / span).toFloat() * height
    val bottom = top + height
    val w = width / columns.size
    columns.forEachIndexed { c, r ->
        val x = c * w
        val yHi = y(r.endInclusive)
        drawRect(lineColor.copy(alpha = 0.18f), Offset(x, yHi), Size(w.coerceAtLeast(1f), bottom - yHi))
        drawRect(lineColor.copy(alpha = 0.7f), Offset(x, yHi), Size(w.coerceAtLeast(1f), (y(r.start) - yHi).coerceAtLeast(strokePx)))
    }
}

/** A grip on a window edge at [x]: a rounded bar the track's height, with two ridges. */
private fun DrawScope.drawGrip(x: Float, top: Float, height: Float, color: Color) {
    val w = HANDLE_HALF_WIDTH.toPx() * 2f
    val gripH = height * 0.62f
    val gripTop = top + (height - gripH) / 2f
    drawRoundRect(color, Offset(x - w / 2f, gripTop), Size(w, gripH), CornerRadius(w / 2f))
    val ridgeH = gripH * 0.4f
    val gap = 2.dp.toPx()
    for (dx in listOf(-gap, gap)) {
        drawLine(
            color = Color.White.copy(alpha = 0.9f),
            start = Offset(x + dx, top + height / 2f - ridgeH / 2f),
            end = Offset(x + dx, top + height / 2f + ridgeH / 2f),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
