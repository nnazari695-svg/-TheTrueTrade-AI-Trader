package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Hyprr's slider (its `DotSlider`, same design): a thin track with discrete dot markers and
 * a transparent default thumb replaced by a hollow circle outlined in the primary color.
 * FreqDroid's inactive track is `surfaceVariant` (Hyprr's `surface` is the page colour here,
 * so the track vanished in light mode) and the thumb is filled with the page background.
 *
 * @param dotValues  Marker positions on the value axis. The track segment up to a dot is
 *                   drawn in the primary color when [value] reaches that dot.
 * @param equallySpacedDots  When true, dots are laid out at equal pixel intervals
 *                   regardless of their actual values, and the thumb's pixel position is
 *                   piecewise-linear across segments. Useful for non-linear scales
 *                   (e.g. leverage [1, 5, 10, 25, 50, 100]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DotSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    dotValues: List<Float>,
    modifier: Modifier = Modifier,
    equallySpacedDots: Boolean = false
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackInactive = MaterialTheme.colorScheme.surfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.background
    val dotSize = 8.dp
    val thumbSize = 20.dp
    val rangeMin = valueRange.start
    val rangeMax = valueRange.endInclusive
    val rangeSpan = rangeMax - rangeMin

    fun valueToVisualFraction(v: Float): Float {
        if (!equallySpacedDots || dotValues.size < 2) {
            return if (rangeSpan > 0f) ((v - rangeMin) / rangeSpan).coerceIn(0f, 1f) else 0f
        }
        val sorted = dotValues
        val segmentCount = sorted.size - 1
        for (i in 0 until segmentCount) {
            if (v <= sorted[i + 1]) {
                val segStart = sorted[i]
                val segEnd = sorted[i + 1]
                val segFraction = if (segEnd > segStart) ((v - segStart) / (segEnd - segStart)).coerceIn(0f, 1f) else 0f
                return (i + segFraction) / segmentCount
            }
        }
        return 1f
    }

    fun visualFractionToValue(f: Float): Float {
        if (!equallySpacedDots || dotValues.size < 2) {
            return rangeMin + f * rangeSpan
        }
        val sorted = dotValues
        val segmentCount = sorted.size - 1
        val scaledPos = f * segmentCount
        val segIndex = scaledPos.toInt().coerceIn(0, segmentCount - 1)
        val segFraction = scaledPos - segIndex
        val segStart = sorted[segIndex]
        val segEnd = sorted[(segIndex + 1).coerceAtMost(sorted.lastIndex)]
        return segStart + segFraction * (segEnd - segStart)
    }

    val visualFraction = valueToVisualFraction(value)

    Box(
        modifier = modifier.height(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = thumbSize / 2)
        ) {
            val trackHeight = 4.dp.toPx()
            val dotRadius = (dotSize / 2).toPx()
            val trackY = size.height / 2
            val trackWidth = size.width
            val activeWidth = trackWidth * visualFraction

            drawRoundRect(
                color = trackInactive,
                topLeft = Offset(0f, trackY - trackHeight / 2),
                size = Size(trackWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2)
            )

            if (activeWidth > 0f) {
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(0f, trackY - trackHeight / 2),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2)
                )
            }

            dotValues.forEachIndexed { index, v ->
                val dotFrac = if (equallySpacedDots && dotValues.size > 1) {
                    index.toFloat() / (dotValues.size - 1)
                } else {
                    if (rangeSpan > 0f) ((v - rangeMin) / rangeSpan).coerceIn(0f, 1f) else 0f
                }
                val dotX = trackWidth * dotFrac
                val isActive = value >= v

                val fillColor = if (isActive) trackInactive else primaryColor
                val borderColor = if (isActive) primaryColor else trackInactive

                drawCircle(
                    color = borderColor,
                    radius = dotRadius,
                    center = Offset(dotX, trackY)
                )
                drawCircle(
                    color = fillColor,
                    radius = dotRadius - 1.dp.toPx(),
                    center = Offset(dotX, trackY)
                )
            }
        }

        // Invisible-tracks Slider for gesture handling; thumb is the hollow circle.
        // material3 1.13 takes a custom thumb only with a SliderState: it follows [value], and
        // a drag goes to onValueChange, which moves [value].
        val sliderState = remember { SliderState(visualFraction, 0, 0f..1f) }
        SideEffect { sliderState.value = visualFraction }
        Slider(
            state = sliderState,
            onValueChange = { frac: Float -> onValueChange(visualFractionToValue(frac)) },
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = Color.Transparent,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(thumbSize)
                        .border(2.dp, primaryColor, RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .background(surfaceColor)
                )
            }
        )
    }
}
