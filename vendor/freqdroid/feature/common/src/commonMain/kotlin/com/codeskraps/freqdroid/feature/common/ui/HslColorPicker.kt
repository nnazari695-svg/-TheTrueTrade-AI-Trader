package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.codeskraps.freqdroid.feature.common.theme.hslToColor
import com.codeskraps.freqdroid.feature.common.theme.toHsl
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun HslColorPicker(
    color: Color,
    onColorChanged: (Color) -> Unit,
    modifier: Modifier = Modifier
) {
    val (initH, initS, initL) = color.toHsl()
    var hue by remember(color) { mutableFloatStateOf(initH) }
    var sat by remember(color) { mutableFloatStateOf(initS) }
    var lit by remember(color) { mutableFloatStateOf(initL) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) / 2f
                    val ringOuter = radius
                    val ringInner = radius * 0.72f
                    val squareHalf = ringInner * 0.70f

                    val pos = change.position
                    val dx = pos.x - centre.x
                    val dy = pos.y - centre.y
                    val dist = sqrt(dx * dx + dy * dy)

                    if (dist in ringInner..ringOuter) {
                        var angle = (atan2(dy, dx) * 180f / PI.toFloat()) + 90f
                        if (angle < 0f) angle += 360f
                        hue = angle % 360f
                        onColorChanged(hslToColor(hue, sat, lit))
                    } else if (dist < ringInner) {
                        val sx = ((dx / squareHalf + 1f) / 2f).coerceIn(0f, 1f)
                        val sy = (1f - (dy / squareHalf + 1f) / 2f).coerceIn(0f, 1f)
                        sat = sx
                        lit = 0.15f + sy * 0.70f
                        onColorChanged(hslToColor(hue, sat, lit))
                    }
                }
            }
    ) {
        val centre = Offset(size.width / 2f, size.height / 2f)
        val radius = minOf(size.width, size.height) / 2f
        val ringOuter = radius - 4f
        val ringInner = radius * 0.72f
        val squareHalf = ringInner * 0.70f

        drawHueRing(centre, ringInner, ringOuter)
        drawSLSquare(centre, squareHalf, hue)
        drawHueThumb(centre, (ringInner + ringOuter) / 2f, hue)
        drawSLThumb(centre, squareHalf, sat, lit)
    }
}

private fun DrawScope.drawHueRing(centre: Offset, inner: Float, outer: Float) {
    val strokeW = outer - inner
    val midR = (inner + outer) / 2f
    for (i in 0 until 360) {
        val startAngle = i.toFloat() - 90f
        drawArc(
            color = hslToColor(i.toFloat(), 1f, 0.5f),
            startAngle = startAngle,
            sweepAngle = 1.5f,
            useCenter = false,
            topLeft = Offset(centre.x - midR, centre.y - midR),
            size = Size(midR * 2, midR * 2),
            style = Stroke(width = strokeW + 1f)
        )
    }
}

private fun DrawScope.drawSLSquare(centre: Offset, half: Float, hue: Float) {
    val topLeft = Offset(centre.x - half, centre.y - half)
    val size = Size(half * 2, half * 2)

    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.White, hslToColor(hue, 1f, 0.5f)),
            startX = topLeft.x,
            endX = topLeft.x + size.width
        ),
        topLeft = topLeft,
        size = size
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startY = topLeft.y,
            endY = topLeft.y + size.height
        ),
        topLeft = topLeft,
        size = size
    )
}

private fun DrawScope.drawHueThumb(centre: Offset, ringMidRadius: Float, hue: Float) {
    val angleRad = ((hue - 90f) * PI / 180f).toFloat()
    val tx = centre.x + ringMidRadius * cos(angleRad)
    val ty = centre.y + ringMidRadius * sin(angleRad)
    drawCircle(color = Color.Black, radius = 10f, center = Offset(tx, ty))
    drawCircle(color = Color.White, radius = 8f, center = Offset(tx, ty))
}

private fun DrawScope.drawSLThumb(centre: Offset, half: Float, sat: Float, lit: Float) {
    val mappedLit = (lit - 0.15f) / 0.70f
    val tx = centre.x + (sat * 2f - 1f) * half
    val ty = centre.y - (mappedLit * 2f - 1f) * half
    drawCircle(color = Color.Black, radius = 10f, center = Offset(tx, ty))
    drawCircle(color = Color.White, radius = 8f, center = Offset(tx, ty))
}
