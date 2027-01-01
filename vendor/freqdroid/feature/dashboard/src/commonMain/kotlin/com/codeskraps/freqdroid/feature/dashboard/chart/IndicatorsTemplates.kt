package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.isEmpty
import com.codeskraps.freqdroid.domain.model.groups
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest

@Composable
internal fun ColumnScope.TemplatesPage(
    templates: List<PlotConfig>,
    strategy: PlotConfig?,
    canSave: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onOpen: (Long?) -> Unit,
) {
    PageHeader("Templates", onBack)
    TextButton(onClick = onSave, enabled = canSave, modifier = Modifier.padding(horizontal = 8.dp)) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Save current indicators")
    }
    if (templates.isEmpty() && strategy == null) {
        EmptyNote("No templates yet.")
    } else {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            if (strategy != null) {
                item(key = "strategy") {
                    TemplateRow(STRATEGY_TEMPLATE_NAME, strategy, note = "From the strategy") { onOpen(null) }
                }
            }
            items(templates, key = { it.id }) { t ->
                TemplateRow(t.name, t, note = if (t.botId == null) "Every bot" else null) { onOpen(t.id) }
            }
        }
    }
}

@Composable
private fun TemplateRow(name: String, template: PlotConfig, note: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                template.groups.joinToString(", ") { it.tag }.ifEmpty { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** Names the chart's indicators as a template for this bot; the set is listed under the name. */
@Composable
internal fun ColumnScope.SaveTemplatePage(
    plot: PlotConfig,
    taken: Set<String>,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val trimmed = name.trim()
    PageHeader("Save as a template", onBack, subtitle = if (LocalBacktest.current == null) "For this bot" else "For this server's backtests")
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Name") },
        supportingText = if (trimmed in taken) {
            { Text("Replaces the template with this name") }
        } else null,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    )
    TemplateContents(plot, Modifier.weight(1f, fill = false))
    Button(
        onClick = { onSave(trimmed) },
        enabled = trimmed.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
    ) { Text("Save") }
}

/** One template: what's in it, and Load (replaces the chart's indicators) or Delete. */
@Composable
internal fun ColumnScope.TemplatePage(
    name: String,
    template: PlotConfig,
    note: String?,
    onBack: () -> Unit,
    onLoad: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    PageHeader(name, onBack)
    TemplateContents(template, Modifier.weight(1f, fill = false))
    Text(
        listOfNotNull(note, "Loading it replaces the chart's indicators.").joinToString(" "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onDelete != null) {
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
        Button(onClick = onLoad, modifier = Modifier.weight(1f)) { Text("Load") }
    }
}

@Composable
private fun TemplateContents(plot: PlotConfig, modifier: Modifier) {
    LazyColumn(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        items(plot.groups, key = { "${it.panel}:${it.tag}" }) { group ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorDots(group.members.map { it.config.color }, if (group.hidden) 0.4f else 1f)
                Spacer(Modifier.width(12.dp))
                Text(group.tag, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    group.panel.label(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
    }
}
