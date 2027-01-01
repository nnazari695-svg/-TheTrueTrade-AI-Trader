package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.MAX_COMPARED
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.ActionSheet
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.SheetButton
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import com.codeskraps.freqdroid.feature.common.ui.walletSeriesPalette
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.dashboard.general.FEW_TRADES_TO_COMPARE
import com.codeskraps.freqdroid.feature.dashboard.general.Note
import com.codeskraps.freqdroid.feature.dashboard.general.SummaryCard
import com.codeskraps.freqdroid.feature.dashboard.general.windowLabel

/** The label column, and the least a column of figures can be beside it. */
private val LabelWidth = 150.dp
private val MinValueWidth = 104.dp

/** From here the settings are beside the figures. */
private val TwoCardsWidth = 1000.dp

/** Saved backtests side by side: a growth line each, their figures, and the settings that differ. */
@Composable
fun BacktestCompareContent(route: AppRoute.BacktestCompare) {
    val navigator = LocalAppNavigator.current
    val model = rememberViewModel<BacktestCompareViewModel>()
    LaunchedEffect(route) { model.open(route.runs.map { BacktestKey(it.serverId, it.file, it.strategy) }, route.botId) }
    LifecycleResumeEffect(model) {
        model.startAutoSync()
        onPauseOrDispose { model.stopAutoSync() }
    }
    val state by model.state.collectAsState()
    var picking by rememberSaveable { mutableStateOf(false) }

    ProvideChrome(
        ScreenChrome(
            title = "Compare",
            subtitle = state.days?.takeIf { state.opening == null }?.let(::windowLabel),
            items = listOfNotNull(
                ChromeAction(ChromeIcon.Add, "Compare with a bot", onClick = { picking = true })
                    .takeIf { state.bots.isNotEmpty() && state.opening == null }
            )
        )
    )
    if (picking) BotSheet(state, model::toggleBot, onDismiss = { picking = false })

    state.opening?.let { at ->
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            FreqDroidSpinner()
            Note(if (route.runs.size > 1) "Getting backtest $at of ${route.runs.size}. A long one can take a while." else "Getting the backtest. A long one can take a while.")
        }
        return
    }

    val colors = walletSeriesPalette(MaterialTheme.colorScheme.primary, state.columns.size)
    val labels = columnLabels(state.columns, rememberDisplayTimeZone().let { zone -> { ms: Long -> formatBotTime(ms, zone) } })
    val shown = state.columns.mapIndexed { i, column -> ShownColumn(column, labels[i], colors[i]) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp + LocalBottomBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val strategies = remember(state.columns, labels) { compareStrategies(state.columns, labels.map { it.name }) }
        CompareNotes(state, shown, strategies.warnings, model)
        if (shown.any { it.column.figures?.growth?.isNotEmpty() == true }) GrowthCard(shown)
        val table = @Composable {
            FiguresCard(shown) { column ->
                column.key?.let { navigator.push(AppRoute.BacktestResult(it.serverId, it.filename, it.strategy)) }
                    ?: column.bot?.let { navigator.push(AppRoute.Bot(it.id)) }
            }
        }
        val differences = remember(state.columns) { settingDifferences(state.columns.map { it.settings to (it.key != null) }) } + strategies.differences
        val settings = @Composable { SettingsCard(shown, differences, strategies.notes) }
        BoxWithConstraints {
            if (maxWidth >= TwoCardsWidth && differences.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(3f)) { table() }
                    Box(Modifier.weight(2f)) { settings() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    table()
                    if (state.columns.count { it.settings != null } > 1) settings()
                }
            }
        }
        TradesCard(state, labels)
    }
}

/** A column with what it's called ([label] and, smaller, [detail]) and the colour of its line. */
private class ShownColumn(val column: CompareColumn, val label: ColumnLabel, val color: Color)

/** @property detail what tells it from another run of the same strategy; blank when nothing does. */
internal data class ColumnLabel(val name: String, val detail: String)

/**
 * A backtest is its strategy, then its notes or when it ran; a bot is its name, then its strategy.
 * [time] writes when a backtest ran.
 */
internal fun columnLabels(columns: List<CompareColumn>, time: (Long) -> String): List<ColumnLabel> = columns.map { c ->
    when {
        c.bot != null -> ColumnLabel(c.bot.name, listOf("Real trades", c.strategy).filter { it.isNotBlank() }.joinToString(" · "))
        else -> ColumnLabel(
            c.strategy,
            c.run?.notes?.trim()?.ifBlank { null } ?: c.run?.ranAtMs?.takeIf { it > 0 }?.let { "Ran ${time(it)}" }.orEmpty()
        )
    }
}

/** Over the chart: what days these are, and what to be careful with. */
@Composable
private fun CompareNotes(state: CompareState, shown: List<ShownColumn>, warnings: List<String>, model: BacktestCompareViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.canChoose) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorChip("Days they share", selected = state.days != null, onClick = { model.showEverything(false) })
                SelectorChip("All of each", selected = state.days == null, onClick = { model.showEverything(true) })
            }
        }
        compareNotes(state, shown.map { it.label.name }).forEach { Note(it) }
        warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        shown.filter { it.column.error != null }.forEach {
            Text("${it.label.name}: ${it.column.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (shown.any { it.column.error != null && it.column.key != null }) {
            TextButton(onClick = model::retry) { Text("Retry") }
        }
        state.runAgain?.let { (run, bot) ->
            val navigator = LocalAppNavigator.current
            OutlinedButton(onClick = { navigator.push(AppRoute.BacktestNew(run.key!!.serverId, bot.id, run.fromMs)) }) { Text("Run again to now") }
        }
    }
}

/** What to know before reading the figures. [names] are the columns'. */
internal fun compareNotes(state: CompareState, names: List<String>): List<String> = buildList {
    val ready = state.columns.withIndex().filter { it.value.figures != null }
    when {
        state.columns.size == 1 && state.bots.isNotEmpty() ->
            add("Add a bot to see its real trades beside this backtest, or pick more backtests in the Backtest tab.")
        state.columns.size == 1 -> add("Pick more backtests in the Backtest tab to compare them.")
        state.days != null -> add("${windowLabel(state.days)}: the trades closed in it, in percent of what each had when it began.")
        state.nothingShared -> add("They have no days in common, so each figure is over that column's own dates.")
        state.canChoose -> add("Each figure is over that column's own dates.")
    }
    // Runs with the same trades draw one line over the other: it would look as if some were missing.
    ready.filter { !it.value.figures?.growth.isNullOrEmpty() }.groupBy { it.value.figures?.growth }.values.filter { it.size > 1 }.forEach { same ->
        add("${same.size} lines are the same (${same.map { names[it.index] }.distinct().joinToString(", ")}), so only the last one shows.")
    }
    val few = ready.filter { (it.value.figures?.closedTrades ?: 0) < FEW_TRADES_TO_COMPARE }.map { names[it.index] }.distinct()
    if (state.columns.size > 1 && few.isNotEmpty()) {
        add("Under $FEW_TRADES_TO_COMPARE closed trades in ${few.joinToString(", ")}: read the figures as rough.")
    }
    val noBalance = ready.filter { it.value.figures?.balance == 0.0 }.map { names[it.index] }.distinct()
    if (noBalance.isNotEmpty()) add("What ${noBalance.joinToString(", ")} had to begin with isn't known, so there are no percentages of it.")
}

@Composable
private fun GrowthCard(shown: List<ShownColumn>) {
    SummaryCard("Growth", note = "Closed profit, %") {
        val series = remember(shown.map { it.column.figures }, shown.map { it.label }, shown.map { it.color }) {
            shown.mapNotNull { s ->
                val growth = s.column.figures?.growth?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                WalletSeries(
                    label = listOf(s.label.name, s.label.detail.takeIf { d -> d.isNotBlank() && shown.count { it.label.name == s.label.name } > 1 })
                        .filterNotNull().joinToString(" · ").let { if (it.length > 60) it.take(59) + "…" else it },
                    color = s.color,
                    points = growth.map { WalletChartPoint(it.timestampMs, it.totalQuote) }
                )
            }
        }
        WalletHistoryChart(
            series = series, captureStartMs = null, stakeCurrency = "", zeroLine = true, areAmounts = false,
            modifier = Modifier.fillMaxWidth().height(280.dp)
        )
    }
}

@Composable
private fun FiguresCard(shown: List<ShownColumn>, onOpen: (CompareColumn) -> Unit) {
    // Not remembered: the amounts in it are masked as they're written, and Hide amounts can change meanwhile.
    val rows = compareRows(shown.map { CompareSource(it.column.figures, it.column.report) })
    SummaryCard("Figures", note = if (rows.any { row -> row.values.any { it.best } }) "The best of each row in bold" else null) {
        CompareGrid(shown, onOpen) { stacked ->
            val primary = MaterialTheme.colorScheme.primary
            rows.forEach { row ->
                GridRow(row.label, stacked) { i ->
                    val value = row.values[i]
                    Text(
                        value.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (value.best) FontWeight.Bold else FontWeight.Medium,
                        color = if (value.best) primary else Color.Unspecified,
                        modifier = if (value.best) Modifier.semantics { contentDescription = "${value.text}, the best" } else Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(shown: List<ShownColumn>, differences: List<SettingDifference>, notes: List<String>) {
    SummaryCard("What differs", note = "Settings") {
        if (differences.isEmpty()) {
            Note("They ran with the same settings.")
            notes.forEach { Note(it) }
            return@SummaryCard
        }
        CompareGrid(shown, onOpen = null) { stacked ->
            differences.forEach { difference ->
                GridRow(difference.name, stacked) { i ->
                    Text(
                        difference.values[i]?.let { settingText(it) } ?: UNKNOWN,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        notes.forEach { Note(it) }
    }
}

/**
 * A header per column and [rows], which draw themselves with [GridRow]: a label column and the values
 * beside it, or, when the columns would get too narrow, each label over its values ([rows]' argument).
 */
@Composable
private fun CompareGrid(shown: List<ShownColumn>, onOpen: ((CompareColumn) -> Unit)?, rows: @Composable GridScope.(stacked: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < LabelWidth + MinValueWidth * shown.size
        Column(verticalArrangement = Arrangement.spacedBy(if (stacked) 6.dp else 4.dp)) {
            val scope = GridScope(shown.size)
            with(scope) {
                GridRow("", stacked, labelled = false) { i -> ColumnHeader(shown[i], onOpen) }
                rows(stacked)
            }
        }
    }
}

private class GridScope(val columns: Int)

@Composable
private fun GridScope.GridRow(label: String, stacked: Boolean, labelled: Boolean = true, value: @Composable (Int) -> Unit) {
    val name = @Composable { modifier: Modifier ->
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
    }
    Column(Modifier.fillMaxWidth()) {
        if (labelled) HorizontalDivider(Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        if (stacked && labelled) name(Modifier)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!stacked) name(Modifier.width(LabelWidth - 8.dp))
            repeat(columns) { i -> Box(Modifier.weight(1f)) { value(i) } }
        }
    }
}

/** A column's colour, name and dates; it opens the backtest or the bot with [onOpen]. */
@Composable
private fun ColumnHeader(shown: ShownColumn, onOpen: ((CompareColumn) -> Unit)?) {
    val column = shown.column
    val opens = if (onOpen == null) Modifier else Modifier
        .clip(MaterialTheme.shapes.small)
        .clickable(onClickLabel = if (column.key != null) "Open the backtest" else "Open the bot", role = Role.Button) { onOpen(column) }
    Column(opens.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(shown.color))
            Text(
                shown.label.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        if (onOpen == null) return@Column
        if (shown.label.detail.isNotBlank()) {
            Text(
                shown.label.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        if (column.fromMs != null) {
            Text(
                listOf(column.timeframe, windowLabel(PeriodWindow(column.fromMs, column.toMs.takeIf { column.key != null })))
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (column.figures == null && column.error == null) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
    }
}

/** The trading bots to put beside the backtests. */
@Composable
private fun BotSheet(state: CompareState, onToggle: (Long) -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        title = "Compare with a bot",
        message = "Its real closed trades, over the days the backtests and the bot share.",
        onDismiss = onDismiss
    ) {
        Column {
            state.bots.forEach { bot ->
                val on = bot.id in state.pickedBots
                val enabled = on || !state.isFull
                Row(
                    Modifier.fillMaxWidth().toggleable(value = on, enabled = enabled, role = Role.Checkbox) { onToggle(bot.id) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = on, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
                    Text(bot.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (state.isFull) {
            Text(
                "Up to $MAX_COMPARED can be compared at once.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
        SheetButton("Done", onClick = onDismiss)
    }
}
