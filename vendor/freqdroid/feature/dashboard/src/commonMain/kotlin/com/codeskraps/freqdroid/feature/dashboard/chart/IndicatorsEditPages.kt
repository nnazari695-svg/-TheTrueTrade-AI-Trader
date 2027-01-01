package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.ColorSwatches
import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.IndicatorGroup
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.columns
import com.codeskraps.freqdroid.domain.model.indicator
import com.codeskraps.freqdroid.domain.model.isEmpty
import com.codeskraps.freqdroid.domain.model.groupByTag
import com.codeskraps.freqdroid.domain.model.placeOf

/** The bot's indicators not on the chart yet (its columns by tag), the strategy's first, searchable. */
@Composable
internal fun ColumnScope.AddPage(
    available: List<String>,
    shown: Set<String>,
    strategy: PlotConfig?,
    onBack: () -> Unit,
    onPick: (tag: String, columns: List<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    PageHeader("Add an indicator", onBack, subtitle = "One the strategy computes")
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    )
    val q = query.trim()
    val candidates = groupByTag(available.filter { it !in shown }).filter { (tag, columns) ->
        q.isEmpty() || tag.contains(q, ignoreCase = true) || columns.any { it.contains(q, ignoreCase = true) }
    }.toList()
    val fromStrategy = strategy?.columns.orEmpty()
    val (suggested, others) = candidates.partition { (_, columns) -> columns.any { it in fromStrategy } }
    when {
        available.isEmpty() -> EmptyNote("The strategy's indicators come with the chart's candles. Try again once the chart has loaded.")
        candidates.isEmpty() -> EmptyNote(if (q.isEmpty()) "Every indicator is on the chart." else "Nothing matches \"$q\".")
        else -> LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            if (suggested.isNotEmpty()) {
                item(key = "h:strategy") { SectionLabel("In the strategy's plot config") }
                items(suggested, key = { "s:${it.first}" }) { (tag, columns) ->
                    val colors = columns.map { column -> strategy.placeOf(column)?.let { strategy?.indicator(it, column)?.color } }
                    AddRow(tag, columns, colors) { onPick(tag, columns) }
                }
            }
            if (others.isNotEmpty()) {
                item(key = "h:others") { SectionLabel(if (suggested.isEmpty()) "Indicators" else "Other indicators") }
                items(others, key = { "o:${it.first}" }) { (tag, columns) -> AddRow(tag, columns, null) { onPick(tag, columns) } }
            }
        }
    }
}

@Composable
private fun AddRow(tag: String, columns: List<String>, colors: List<String?>?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Space for the dots either way, so every name lines up.
        ColorDots(colors.orEmpty(), 1f)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis)
            linesOf(tag, columns)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One line of an indicator: its colour, how it's drawn and its stroke, and Reset. */
@Composable
internal fun ColumnScope.EditPage(
    column: String,
    group: IndicatorGroup,
    config: IndicatorConfig,
    onBack: () -> Unit,
    onChange: ((IndicatorConfig) -> IndicatorConfig) -> Unit,
    onReset: () -> Unit,
) {
    PageHeader(
        column,
        onBack,
        subtitle = listOfNotNull(group.tag.takeIf { it != column }, group.panel.label()).joinToString(" · "),
    )
    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
        item(key = "colour") {
            SectionLabel("Colour")
            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                ColorSwatches(
                    palette = PLOT_PALETTE,
                    selected = config.color,
                    onPick = { hex -> if (hex != null) onChange { it.copy(color = hex) } },
                )
            }
        }
        item(key = "type") {
            SectionLabel("Drawn as")
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(ChartType.LINE to "Line", ChartType.BAR to "Bars", ChartType.SCATTER to "Dots").forEach { (type, label) ->
                    TextOption(selected = config.type == type, label = label) { onChange { it.withType(type) } }
                }
            }
        }
        // Lines take a width and a style, dots a size; bars neither.
        if (config.type != ChartType.BAR) {
            item(key = "stroke") {
                SectionLabel(if (config.type == ChartType.SCATTER) "Size" else "Line")
                Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    StrokePicker(
                        color = parseHex(config.color),
                        width = widthLevel(config),
                        style = strokeStyle(config),
                        dots = config.type == ChartType.SCATTER,
                        onWidth = { w -> onChange { it.withWidthLevel(w) } },
                        onStyle = { st -> onChange { it.copy(lineStyle = st.value) } },
                    )
                }
            }
        }
        item(key = "reset") {
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            ) { Text("Reset") }
        }
    }
}
