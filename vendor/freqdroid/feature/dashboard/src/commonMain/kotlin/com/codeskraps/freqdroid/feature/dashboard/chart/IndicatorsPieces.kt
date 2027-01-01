package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.chartlib.util.parseChartColor
import com.codeskraps.freqdroid.domain.model.indicator

// ── Pieces ───────────────────────────────────────────────────────────────────

@Composable
internal fun PageHeader(title: String, onBack: () -> Unit, subtitle: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
internal fun EmptyNote(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
    )
}

/**
 * Width (1 to 4) and style (solid, dashed, dotted) for a line, or the size for dots, each option
 * drawn as a short stretch of that line in its colour.
 */
@Composable
internal fun StrokePicker(
    color: Color,
    width: Int,
    style: StrokeStyle,
    dots: Boolean,
    onWidth: (Int) -> Unit,
    onStyle: (StrokeStyle) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        (1..MAX_WIDTH_LEVEL).forEach { w ->
            StrokeOption(selected = w == width, label = "Width $w", onClick = { onWidth(w) }) {
                if (dots) {
                    Canvas(Modifier.size(12.dp)) { drawCircle(color, radius = DOT_RADII_DP.getValue(w).dp.toPx()) }
                } else {
                    LinePreview(color, widthDp = PREVIEW_WIDTHS_DP.getValue(w), style = StrokeStyle.SOLID)
                }
            }
        }
        if (dots) return@Row
        Spacer(Modifier.width(10.dp))
        StrokeStyle.entries.forEach { st ->
            StrokeOption(selected = st == style, label = st.label, onClick = { onStyle(st) }) {
                LinePreview(color, widthDp = 2f, style = st)
            }
        }
    }
}

/** Dot radius for each size level, as the chart draws it (ChartLib: radius = width × 1.2). */
private val DOT_RADII_DP = mapOf(1 to 1.5f, 2 to 2.5f, 3 to 3.5f, 4 to 4.5f)

/** How thick each width level previews; the chart draws 1 as a hairline and 2 to 4 at 1.5, 2.5, 3.5 dp. */
private val PREVIEW_WIDTHS_DP = mapOf(1 to 0.75f, 2 to 1.5f, 3 to 2.5f, 4 to 3.5f)

@Composable
private fun StrokeOption(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(width = 40.dp, height = 32.dp)
            .clip(MaterialTheme.shapes.small)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.small,
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = label; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun TextOption(selected: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 32.dp)
            .clip(MaterialTheme.shapes.small)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.small,
            )
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun LinePreview(color: Color, widthDp: Float, style: StrokeStyle) {
    Canvas(Modifier.size(width = 26.dp, height = 12.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = widthDp.dp.toPx(),
            pathEffect = when (style) {
                StrokeStyle.SOLID -> null
                StrokeStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 3.dp.toPx()))
                StrokeStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1.5.dp.toPx(), 3.dp.toPx()))
            },
        )
    }
}

/** An indicator's colours, up to three; fixed width so the names line up. */
@Composable
internal fun ColorDots(colors: List<String?>, alpha: Float) {
    Row(Modifier.width(42.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        colors.distinct().take(3).forEach { ColorDot(it, alpha) }
    }
}

/** A line's colour; one without a colour (ChartLib picks it) is an outlined dot. */
@Composable
internal fun ColorDot(hex: String?, alpha: Float) {
    val modifier = Modifier.size(12.dp).clip(CircleShape)
    if (hex == null) {
        Box(modifier.border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f * alpha), CircleShape))
    } else {
        Box(modifier.background(parseHex(hex).copy(alpha = alpha)))
    }
}

/** As the chart reads it: hex, rgb()/rgba() or a CSS name (FreqUI configs use all three). */
internal fun parseHex(hex: String?): Color = parseChartColor(hex) ?: Color.Gray
