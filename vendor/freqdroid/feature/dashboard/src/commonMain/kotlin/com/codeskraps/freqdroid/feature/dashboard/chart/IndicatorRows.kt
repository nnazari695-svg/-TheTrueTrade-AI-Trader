package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.model.IndicatorGroup
import com.codeskraps.freqdroid.domain.model.PlacedIndicator
import com.codeskraps.freqdroid.domain.model.indicator
import com.codeskraps.freqdroid.domain.model.isEmpty
import com.codeskraps.freqdroid.domain.model.groups

// ── Pages ────────────────────────────────────────────────────────────────────

@Composable
internal fun ColumnScope.ListPage(
    groups: List<IndicatorGroup>,
    onAdd: () -> Unit,
    onEdit: (PlacedIndicator) -> Unit,
    onToggle: (PlacedIndicator) -> Unit,
    onRemove: (IndicatorGroup) -> Unit,
    onTemplates: () -> Unit,
    signals: List<SignalKind>,
    showSignals: Boolean,
    onToggleSignals: () -> Unit,
    annotations: List<ChartAnnotation>,
    showAnnotations: Boolean,
    onToggleAnnotations: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Indicators",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAdd) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add")
        }
    }
    if (signals.isNotEmpty()) SignalsRow(signals, showSignals, onToggleSignals)
    if (annotations.isNotEmpty()) AnnotationsRow(annotations, showAnnotations, onToggleAnnotations)
    if (groups.isEmpty()) {
        Text(
            "No indicators on the chart. Add one the strategy computes, or load a template.",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        )
    } else {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            groups.forEach { group ->
                item(key = "h:${group.panel}:${group.tag}") {
                    IndicatorHeader(group, onRemove = { onRemove(group) })
                }
                items(group.members, key = { "l:${it.panel}:${it.column}" }) { line ->
                    LineRow(line, onEdit = { onEdit(line) }, onToggle = { onToggle(line) })
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTemplates).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Templates")
            Text(
                "Save this set, or load the strategy's or a saved one",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** An indicator: its tag and where it's drawn, and the remove for all its lines. */
@Composable
private fun IndicatorHeader(group: IndicatorGroup, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            Text(
                group.tag,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                group.panel.label(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                maxLines = 1,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Close,
                contentDescription = "Remove ${group.tag}",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

/**
 * The strategy's entry and exit signals: one row for the kinds the bot sends ("Long entry, Long
 * exit"), their colours, and an eye. Green entries and amber exits, never the trades' blue and
 * purple.
 */
@Composable
private fun SignalsRow(kinds: List<SignalKind>, shown: Boolean, onToggle: () -> Unit) =
    EyeRow(
        title = "Signals",
        detail = kinds.joinToString(", ") { it.label },
        colors = kinds.map { it.color },
        shown = shown,
        what = "signals",
        onToggle = onToggle,
    )

/**
 * What the strategy's `plot_annotations` draw (areas, lines, points: "2 areas, 14 lines"), their
 * colours, and an eye.
 */
@Composable
private fun AnnotationsRow(annotations: List<ChartAnnotation>, shown: Boolean, onToggle: () -> Unit) =
    EyeRow(
        title = "Annotations",
        detail = annotationSummary(annotations),
        colors = annotations.map { it.color },
        shown = shown,
        what = "annotations",
        onToggle = onToggle,
    )

/** "2 areas, 14 lines, 1 point": how many of each kind, in that order. */
private fun annotationSummary(annotations: List<ChartAnnotation>): String = listOf(
    annotations.count { it is ChartAnnotation.Area } to "area",
    annotations.count { it is ChartAnnotation.Line } to "line",
    annotations.count { it is ChartAnnotation.Point } to "point",
).filter { it.first > 0 }.joinToString(", ") { (n, kind) -> "$n $kind${if (n == 1) "" else "s"}" }

/** A row of what the strategy draws besides its indicators, its colours and an eye. */
@Composable
private fun EyeRow(
    title: String,
    detail: String,
    colors: List<String?>,
    shown: Boolean,
    what: String,
    onToggle: () -> Unit,
) {
    val alpha = if (shown) 1f else 0.4f
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 20.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDots(colors, alpha)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f * alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onToggle) {
            Icon(
                if (shown) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = if (shown) "Hide $what" else "Show $what",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

/** One line of an indicator: its colour and name, tap to restyle, and its eye. */
@Composable
private fun LineRow(line: PlacedIndicator, onEdit: () -> Unit, onToggle: () -> Unit) {
    val shown = !line.config.hidden
    val alpha = if (shown) 1f else 0.4f
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(line.config.color, alpha)
        Spacer(Modifier.width(12.dp))
        Text(
            line.column,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggle) {
            Icon(
                if (shown) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = if (shown) "Hide ${line.column}" else "Show ${line.column}",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}
