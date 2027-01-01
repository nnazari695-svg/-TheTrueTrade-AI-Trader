package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.codeskraps.freqdroid.domain.model.Panel
import com.codeskraps.freqdroid.domain.model.columns
import com.codeskraps.freqdroid.domain.model.indicator
import com.codeskraps.freqdroid.domain.model.isEmpty
import com.codeskraps.freqdroid.domain.model.groupByTag
import com.codeskraps.freqdroid.domain.model.groups

/** The sheet's pages; it moves between them instead of stacking sheets or screens. */
private sealed interface IndicatorsPage {
    data object List : IndicatorsPage
    data object Add : IndicatorsPage
    /** One line of an indicator: its colour, how it's drawn, its stroke. */
    data class Edit(val panel: Panel, val column: String) : IndicatorsPage
    data object Templates : IndicatorsPage
    data object SaveTemplate : IndicatorsPage
    /** A saved template, or the strategy's plot config when [id] is null. */
    data class Template(val id: Long?) : IndicatorsPage
}

/**
 * Everything about the chart's indicators in one sheet (after Hyprr's), opened from the chart's
 * bar. The strategy computes the indicators, and an indicator is the bot's dataframe columns of
 * one tag (macd, macdsignal, macdhist: `groupByTag`). Adding, removing and templates work on
 * whole indicators: Add picks one (it goes where the strategy draws it, else on the price chart or
 * in a panel by its values; see [ChartViewModel.addIndicator]), the list has a header per
 * indicator with its remove, and templates save the set or load one. Its lines are listed under
 * the header, each with an eye and a tap to restyle it. Every change shows at once and is kept
 * for the bot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IndicatorsSheet(viewModel: ChartViewModel, state: ChartState, onDismiss: () -> Unit) {
    var page by remember { mutableStateOf<IndicatorsPage>(IndicatorsPage.List) }
    val plot = state.plot
    val strategy = state.strategyConfig?.takeIf { !it.isEmpty }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // Back on a page goes up a page; on the list it closes the sheet.
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = page != IndicatorsPage.List,
            onBackCompleted = { page = page.up() },
        )
        Column(Modifier.fillMaxWidth().heightIn(min = 360.dp).padding(bottom = 24.dp)) {
            when (val p = page) {
                IndicatorsPage.List -> ListPage(
                    groups = plot.groups,
                    onAdd = { page = IndicatorsPage.Add },
                    onEdit = { page = IndicatorsPage.Edit(it.panel, it.column) },
                    onToggle = { viewModel.toggleLine(it.panel, it.column) },
                    onRemove = viewModel::removeIndicator,
                    onTemplates = { page = IndicatorsPage.Templates },
                    signals = state.signalKinds,
                    showSignals = state.showSignals,
                    onToggleSignals = viewModel::toggleSignals,
                    annotations = state.annotations,
                    showAnnotations = state.showAnnotations,
                    onToggleAnnotations = viewModel::toggleAnnotations,
                )
                IndicatorsPage.Add -> AddPage(
                    // Signals have their own row on the list, with their own eye.
                    available = state.availableColumns.filter { it !in SIGNAL_COLUMNS },
                    shown = plot.columns,
                    strategy = strategy,
                    onBack = { page = IndicatorsPage.List },
                    onPick = { tag, columns ->
                        viewModel.addIndicator(tag, columns)
                        page = IndicatorsPage.List
                    },
                )
                is IndicatorsPage.Edit -> {
                    val group = plot.groups.firstOrNull { it.panel == p.panel && p.column in it.columns }
                    val config = group?.members?.firstOrNull { it.column == p.column }?.config
                    if (group == null || config == null) {
                        // Removed (or replaced by a template) while open.
                        LaunchedEffect(p) { page = IndicatorsPage.List }
                    } else {
                        EditPage(
                            column = p.column,
                            group = group,
                            config = config,
                            onBack = { page = IndicatorsPage.List },
                            onChange = { change -> viewModel.updateIndicator(p.panel, p.column, change) },
                            onReset = { viewModel.resetLine(p.panel, p.column) },
                        )
                    }
                }
                IndicatorsPage.Templates -> TemplatesPage(
                    templates = state.templates,
                    strategy = strategy,
                    canSave = !plot.isEmpty,
                    onBack = { page = IndicatorsPage.List },
                    onSave = { page = IndicatorsPage.SaveTemplate },
                    onOpen = { page = IndicatorsPage.Template(it) },
                )
                IndicatorsPage.SaveTemplate -> SaveTemplatePage(
                    plot = plot,
                    taken = state.templates.filter { it.botId != null }.map { it.name }.toSet(),
                    onBack = { page = IndicatorsPage.Templates },
                    onSave = { name ->
                        viewModel.saveTemplate(name)
                        page = IndicatorsPage.Templates
                    },
                )
                is IndicatorsPage.Template -> {
                    val template = if (p.id == null) strategy else state.templates.firstOrNull { it.id == p.id }
                    if (template == null) {
                        LaunchedEffect(p) { page = IndicatorsPage.Templates }
                    } else {
                        TemplatePage(
                            name = if (p.id == null) STRATEGY_TEMPLATE_NAME else template.name,
                            template = template,
                            note = when {
                                p.id == null -> "The strategy's own plot config."
                                template.botId == null -> "Saved before templates were per bot: every bot has it."
                                else -> null
                            },
                            onBack = { page = IndicatorsPage.Templates },
                            onLoad = {
                                viewModel.loadTemplate(template)
                                page = IndicatorsPage.List
                            },
                            onDelete = if (p.id == null) null else {
                                {
                                    viewModel.deleteTemplate(p.id)
                                    page = IndicatorsPage.Templates
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun IndicatorsPage.up(): IndicatorsPage = when (this) {
    IndicatorsPage.SaveTemplate, is IndicatorsPage.Template -> IndicatorsPage.Templates
    else -> IndicatorsPage.List
}

internal fun Panel.label(): String = when (this) {
    Panel.Main -> "Main chart"
    is Panel.Sub -> "Subplot · $name"
}

/** An indicator's lines when they aren't just its tag (macd: "macd, macdsignal, macdhist"). */
internal fun linesOf(tag: String, columns: List<String>): String? =
    columns.takeUnless { it == listOf(tag) }?.joinToString(", ")
