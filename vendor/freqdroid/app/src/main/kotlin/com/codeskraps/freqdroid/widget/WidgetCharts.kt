package com.codeskraps.freqdroid.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.codeskraps.freqdroid.feature.common.widget.WidgetChart
import kotlin.math.roundToInt

/**
 * [chart] filling [modifier]'s space. Glance can't draw, so each colour is a white bitmap of about
 * [size], tinted by the launcher, which keeps it right when the phone's theme changes.
 */
@Composable
internal fun ChartImage(
    context: Context,
    chart: WidgetChart,
    size: DpSize,
    colors: WidgetColors,
    description: String,
    modifier: GlanceModifier,
) {
    val density = context.resources.displayMetrics.density
    val w = (size.width.value * density).roundToInt().coerceIn(1, MAX_WIDTH_PX)
    val h = (size.height.value * density).roundToInt().coerceIn(1, MAX_HEIGHT_PX)
    Box(modifier = modifier.semantics { contentDescription = description }) {
        when (chart) {
            is WidgetChart.Line -> {
                val scale = LineScale(chart.points, h, inset = STROKE_DP * density)
                val path = linePath(chart.points, w, scale)
                // See-through in the bitmap, not in the tint: the launcher ignores a tint's alpha.
                Layer(colors.line, bitmap(w, h) { canvas ->
                    val area = Path(path).apply {
                        lineTo(w.toFloat(), scale.y(0.0))
                        lineTo(0f, scale.y(0.0))
                        close()
                    }
                    canvas.drawPath(area, white().apply { alpha = FILL_ALPHA })
                })
                Layer(colors.line, bitmap(w, h) { canvas ->
                    canvas.drawPath(path, white().apply {
                        style = Paint.Style.STROKE
                        strokeWidth = STROKE_DP * density
                        strokeJoin = Paint.Join.ROUND
                    })
                })
            }
            is WidgetChart.Bars -> {
                Layer(colors.profit, bitmap(w, h) { it.drawBars(chart.values, positive = true, w, h) })
                Layer(colors.loss, bitmap(w, h) { it.drawBars(chart.values, positive = false, w, h) })
            }
        }
    }
}

private const val STROKE_DP = 2f
private const val FILL_ALPHA = 46 // of 255
// Every bitmap goes to the launcher with the widget, which Android limits in size.
private const val MAX_WIDTH_PX = 1000
private const val MAX_HEIGHT_PX = 500

@Composable
private fun Layer(color: ColorProvider, bitmap: Bitmap) {
    Image(
        provider = ImageProvider(bitmap),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        colorFilter = ColorFilter.tint(color),
        modifier = GlanceModifier.fillMaxSize()
    )
}

private fun white() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

private inline fun bitmap(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap =
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

/** Where a profit goes in a chart [h] high. [points] start at 0, so 0 is always in it. */
private class LineScale(points: List<Double>, private val h: Int, private val inset: Float) {
    private val min = points.min()
    private val range = (points.max() - min).takeIf { it > 0 } ?: 1.0
    fun y(value: Double): Float = h - inset - ((value - min) / range * (h - 2 * inset)).toFloat()
}

private fun linePath(points: List<Double>, w: Int, scale: LineScale): Path =
    Path().apply {
        points.forEachIndexed { i, value ->
            val x = w * i / (points.size - 1).coerceAtLeast(1).toFloat()
            val y = scale.y(value)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }

private fun Canvas.drawBars(values: List<Double>, positive: Boolean, w: Int, h: Int) {
    val top = maxOf(values.max(), 0.0)
    val bottom = minOf(values.min(), 0.0)
    val range = (top - bottom).takeIf { it > 0 } ?: return
    val zero = (top / range * h).toFloat()
    val slot = w / values.size.toFloat()
    val paint = white()
    values.forEachIndexed { i, value ->
        if (value == 0.0 || (value > 0) != positive) return@forEachIndexed
        val length = (kotlin.math.abs(value) / range * h).toFloat().coerceAtLeast(2f)
        val left = i * slot + slot * 0.15f
        val right = (i + 1) * slot - slot * 0.15f
        if (positive) drawRect(left, zero - length, right, zero, paint)
        else drawRect(left, zero, right, zero + length, paint)
    }
}
