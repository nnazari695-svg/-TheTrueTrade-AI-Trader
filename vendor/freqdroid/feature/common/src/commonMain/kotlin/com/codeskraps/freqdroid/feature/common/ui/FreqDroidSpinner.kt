package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

@Composable
fun FreqDroidSpinner(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary

    val transition = rememberInfiniteTransition()

    // Ring rotations — three rings at different speeds and directions
    val ring1Angle by transition.animateRotation(3000)
    val ring2Angle by transition.animateRotation(4500, reverse = true)
    val ring3Angle by transition.animateRotation(6000)

    // Pulse scale 1.0 → 1.05
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // Three dots with staggered fade
    val dot1Alpha by transition.animateDotAlpha(0)
    val dot2Alpha by transition.animateDotAlpha(300)
    val dot3Alpha by transition.animateDotAlpha(600)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                // ── Orbiting rings ──
                Canvas(modifier = Modifier.matchParentSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawRing(ring1Angle, cx, cy, radius = cx * 0.92f, primary.copy(alpha = 0.7f), sweepAngle = 120f)
                    drawRing(ring2Angle, cx, cy, radius = cx * 0.78f, primary.copy(alpha = 0.45f), sweepAngle = 100f)
                    drawRing(ring3Angle, cx, cy, radius = cx * 0.64f, primary.copy(alpha = 0.25f), sweepAngle = 80f)
                }

                // ── FreqDroid robot (pulsing) ──
                Icon(
                    imageVector = FreqDroidIcon,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier
                        .size(width = (40f * 340f / 526f).dp, height = 40.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                        }
                )
            }

            Spacer(Modifier.height(12.dp))

            // ── "Loading..." with staggered dots ──
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "Loading",
                    style = MaterialTheme.typography.bodySmall,
                    color = primary
                )
                Text(".", style = MaterialTheme.typography.bodySmall, color = primary.copy(alpha = dot1Alpha))
                Text(".", style = MaterialTheme.typography.bodySmall, color = primary.copy(alpha = dot2Alpha))
                Text(".", style = MaterialTheme.typography.bodySmall, color = primary.copy(alpha = dot3Alpha))
            }
        }
    }
}

// ── Drawing helpers ──────────────────────────────────────────────────────────

private fun DrawScope.drawRing(
    angle: Float,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    sweepAngle: Float
) {
    val strokeWidth = radius * 0.08f
    rotate(angle, pivot = Offset(cx, cy)) {
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}

// ── Animation helpers ────────────────────────────────────────────────────────

@Composable
private fun InfiniteTransition.animateRotation(
    durationMs: Int,
    reverse: Boolean = false
) = animateFloat(
    initialValue = if (reverse) 360f else 0f,
    targetValue = if (reverse) 0f else 360f,
    animationSpec = infiniteRepeatable(
        animation = tween(durationMs, easing = LinearEasing),
        repeatMode = RepeatMode.Restart
    ),
    label = "ring_${durationMs}_$reverse"
)

@Composable
private fun InfiniteTransition.animateDotAlpha(delayMs: Int) = animateFloat(
    initialValue = 0.2f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
        animation = tween(800, delayMillis = delayMs, easing = LinearEasing),
        repeatMode = RepeatMode.Reverse
    ),
    label = "dot_$delayMs"
)
