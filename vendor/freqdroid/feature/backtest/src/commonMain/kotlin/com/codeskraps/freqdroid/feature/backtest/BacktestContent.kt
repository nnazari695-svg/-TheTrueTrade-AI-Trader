package com.codeskraps.freqdroid.feature.backtest

import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.feature.common.ui.ActionSheet
import com.codeskraps.freqdroid.feature.common.ui.ConfirmSheet
import com.codeskraps.freqdroid.feature.common.ui.SheetButton
import com.codeskraps.freqdroid.feature.common.ui.SheetError
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.feature.common.navigation.BacktestRef
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.navigation.MAX_COMPARED
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.feature.common.navigation.openBeside
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.SearchField
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.utcDateParts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/**
 * The Backtest tab, there while a backtest server is saved (FreqTrade's webserver mode): each server
 * with its saved backtests, the newest first. A run opens its result on the Stats pages.
 */
@Composable
fun BacktestContent() {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<BacktestViewModel>()
    val state by viewModel.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    ProvideChrome(
        ScreenChrome(
            title = "Backtest",
            items = listOfNotNull(
                ChromeAction(ChromeIcon.Refresh, "Refresh", onClick = viewModel::refresh),
                ChromeAction(ChromeIcon.Settings, "Settings", onClick = { navigator.push(AppRoute.Settings) })
                    .takeUnless { LocalWideShell.current }
            )
        )
    )

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    val servers = state.servers.orEmpty()
    // Few runs are read at a glance; the search would only push them down.
    val searchable = servers.sumOf { it.runs.orEmpty().size } >= SEARCH_FROM
    val shownQuery = if (searchable) query else ""
    // Nothing to tick with a single run: the result has its own Compare, for a bot.
    val canCompare = servers.sumOf { it.runs.orEmpty().size } > 1
    val picked = state.picked
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + if (picked.isEmpty()) LocalBottomBarPadding.current else 0.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (searchable) item(key = "search") {
                // The field has a margin of its own.
                SearchField(query, { query = it }, "Search strategy, timeframe or notes")
            }
            servers.forEach { server ->
                item(key = "server:${server.bot.id}") {
                    ServerCard(
                        server = server,
                        progress = state.progress[server.bot.id],
                        bots = state.bots,
                        onNew = { navigator.push(AppRoute.BacktestNew(server.bot.id)) },
                        download = state.downloads[server.bot.id],
                        onCandles = { navigator.push(AppRoute.BacktestCandles(server.bot.id)) },
                        onDismissDownload = { viewModel.dismissDownload(server.bot.id) },
                        onStop = { viewModel.stop(server.bot.id) },
                        onOpen = {
                            viewModel.dismiss(server.bot.id)
                            navigator.push(it)
                        },
                        onDismiss = { viewModel.dismiss(server.bot.id) },
                        onEdit = { navigator.push(AppRoute.BotSetup(server.bot.id)) },
                        onMove = { viewModel.moveToBots(server.bot.id) }
                    )
                }
                // Started as a trading bot now, it can't open them.
                if (server.check == ServerCheck.NOW_TRADING) return@forEach
                val runs = server.runs.orEmpty().matching(shownQuery)
                items(runs, key = { "run:${server.bot.id}:${BacktestResults.profitKey(it.filename, it.strategy)}" }) { run ->
                    val route = AppRoute.BacktestResult(server.bot.id, run.filename, run.strategy)
                    val key = BacktestKey(server.bot.id, run.filename, run.strategy)
                    RunCard(
                        run = run,
                        profit = state.profits[server.bot.id]?.get(BacktestResults.profitKey(run.filename, run.strategy)),
                        modifier = Modifier.openBeside(route, CardDefaults.shape),
                        ticked = (key in picked).takeIf { canCompare },
                        canTick = key in picked || picked.size < MAX_COMPARED,
                        onTick = { viewModel.togglePicked(key) },
                        onMore = { viewModel.act(key) },
                        onClick = { navigator.push(route) }
                    )
                }
                if (runs.isEmpty() && shownQuery.isNotBlank() && server.runs != null) {
                    item(key = "none:${server.bot.id}") { Note("No backtest here matches “$shownQuery”.") }
                }
            }
        }
        if (picked.isNotEmpty()) {
            CompareBar(picked, onClear = viewModel::clearPicked) { navigator.push(it) }
        }
    }
    state.action?.let { action ->
        RunSheet(action, viewModel)
        // The result beside the list is of a file that's gone.
        val beside = LocalPaneDetail.current
        LaunchedEffect(action.deleted) {
            if (!action.deleted) return@LaunchedEffect
            if (beside is AppRoute.BacktestResult && beside.serverId == action.key.serverId && beside.file == action.key.filename) navigator.pop()
            viewModel.endAction()
        }
    }
}

/** A saved run's notes, and deleting it. */
@Composable
private fun RunSheet(action: RunAction, viewModel: BacktestViewModel) {
    var deleting by remember(action.key) { mutableStateOf(false) }
    if (deleting) {
        val others = action.alsoDeletes
        ConfirmSheet(
            title = "Delete this backtest?",
            message = "${action.key.strategy} is deleted from the server, and can't be brought back." +
                if (others.isEmpty()) "" else " So is the rest of its file: ${others.joinToString(", ")}.",
            confirmLabel = "Delete",
            onConfirm = viewModel::delete,
            onDismiss = viewModel::endAction,
            isLoading = action.working,
            error = action.error,
            destructive = true
        )
        return
    }
    var notes by rememberSaveable(action.key.filename, action.key.strategy) { mutableStateOf(action.notes) }
    ActionSheet(title = action.key.strategy, onDismiss = viewModel::endAction, isLoading = action.working) {
        OutlinedTextField(
            notes, { notes = it }, label = { Text("Notes") }, minLines = 2, maxLines = 6,
            supportingText = { Text("Saved on the server, with the backtest.") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        SheetButton("Save notes", { viewModel.saveNotes(notes) }, isLoading = action.working, enabled = notes.trim() != action.notes)
        SheetError(action.error)
        TextButton(onClick = { deleting = true }, enabled = !action.working, modifier = Modifier.fillMaxWidth()) {
            Text("Delete backtest", color = MaterialTheme.colorScheme.error)
        }
    }
}

/** Under the list while runs are ticked: opens them side by side. */
@Composable
private fun CompareBar(picked: List<BacktestKey>, onClear: () -> Unit, onCompare: (AppRoute) -> Unit) {
    val route = AppRoute.BacktestCompare(picked.map { BacktestRef(it.serverId, it.filename, it.strategy) })
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(onClick = onClear) { Text("Clear") }
        Button(
            onClick = { onCompare(route) },
            enabled = picked.size > 1 && LocalPaneDetail.current != route,
            modifier = Modifier.weight(1f)
        ) { Text(if (picked.size > 1) "Compare ${picked.size} backtests" else "Tick another to compare", maxLines = 1) }
    }
}

/** From this many runs there's a search. */
private const val SEARCH_FROM = 8

/** The runs with every word of [query] in their strategy, timeframe or notes. */
internal fun List<BacktestRun>.matching(query: String): List<BacktestRun> {
    val words = query.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { run ->
        val text = "${run.strategy} ${run.timeframe} ${run.notes}"
        words.all { text.contains(it, ignoreCase = true) }
    }
}

/** A saved backtest: its strategy and what it made (once opened), what it covers, when it ran and its notes. */
@Composable
private fun RunCard(
    run: BacktestRun, profit: Double?, modifier: Modifier,
    /** Whether it's ticked to compare; null when there's nothing to compare it with. */
    ticked: Boolean?,
    canTick: Boolean,
    onTick: () -> Unit,
    onMore: () -> Unit,
    onClick: () -> Unit
) {
    val zone = rememberDisplayTimeZone()
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(), colors = freqCardColors()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ticked?.let {
                Checkbox(
                    checked = it, onCheckedChange = { onTick() }, enabled = canTick,
                    modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = "Compare ${run.strategy}" }
                )
            }
            Column(
                Modifier.weight(1f).padding(start = if (ticked == null) 16.dp else 0.dp).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        run.strategy,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // The server's list doesn't have it: known once the run has been opened here.
                    profit?.let {
                        Text(fmtSignedPct(it * 100), style = MaterialTheme.typography.titleSmall, color = if (it >= 0) ColorProfit else ColorLoss)
                    }
                }
                Note(
                    listOf(
                        runDates(run),
                        listOf(run.timeframe, run.timeframeDetail).filter { it.isNotBlank() }.joinToString(" / ")
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                )
                if (run.ranAtMs > 0) Note("Ran ${formatBotTime(run.ranAtMs, zone)}")
                if (run.notes.isNotBlank()) {
                    Text(run.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, contentDescription = "Notes and delete, ${run.strategy}") }
        }
    }
}

/** "Mar 1 – Dec 1, 2026" in UTC, as the strategy traded; blank when the file doesn't say. */
internal fun runDates(run: BacktestRun): String {
    val from = utcDateParts(run.fromMs ?: return "")
    val to = utcDateParts(run.toMs ?: return "")
    val year = if (from.year != to.year) ", ${from.year}" else ""
    return "${MONTHS[from.month - 1]} ${from.day}$year – ${MONTHS[to.month - 1]} ${to.day}, ${to.year}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerCard(
    server: BacktestServer, progress: BacktestProgress?, bots: Map<Long, String>, download: DownloadProgress?, onCandles: () -> Unit, onDismissDownload: () -> Unit, onNew: () -> Unit, onStop: () -> Unit, onOpen: (AppRoute) -> Unit,
    onDismiss: () -> Unit, onEdit: () -> Unit, onMove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val (icon, tint, label) = when (server.check) {
        ServerCheck.CHECKING -> Triple(Icons.Default.HourglassEmpty, colors.onSurfaceVariant, "Checking…")
        ServerCheck.READY -> Triple(Icons.Default.CheckCircle, ColorProfit, "Ready")
        ServerCheck.UNAUTHORIZED -> Triple(
            Icons.Default.Block, colors.error, if (server.bot.needsCredentials) "Re-enter password" else "Unauthorized"
        )
        ServerCheck.UNREACHABLE -> Triple(Icons.Default.WifiOff, ColorLoss, "Offline")
        ServerCheck.NOW_TRADING -> Triple(Icons.Default.SwapHoriz, colors.primary, "Now a trading bot")
    }
    Card(modifier = Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Text(server.bot.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                Text(label, style = MaterialTheme.typography.bodySmall, color = tint)
            }
            Text(server.bot.apiUrl, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            when (server.check) {
                ServerCheck.READY -> {
                    Note(
                        server.runsError ?: when (server.runs?.size) {
                            null -> "Getting its backtests…"
                            0 -> "No saved backtests yet. Run one here, or on the server with freqtrade backtesting."
                            1 -> "1 saved backtest"
                            else -> "${server.runs.size} saved backtests"
                        }
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // One at a time: the server refuses a second.
                        if (progress !is BacktestProgress.Running) FilledTonalButton(onClick = onNew) { Text("New backtest") }
                        TextButton(onClick = onCandles) { Text("Candles") }
                    }
                }
                ServerCheck.NOW_TRADING -> {
                    Note("This server was started as a trading bot. Move it to Bots to see its trades.")
                    FilledTonalButton(onClick = onMove) { Text("Move to Bots") }
                }
                ServerCheck.UNAUTHORIZED -> OutlinedButton(onClick = onEdit) { Text("Edit login") }
                ServerCheck.CHECKING, ServerCheck.UNREACHABLE -> Unit
            }
            progress?.let { BacktestProgressView(it, bots, onStop, onOpen, onDismiss, Modifier.padding(top = 8.dp)) }
            download?.let { DownloadProgressView(it, onDismissDownload, Modifier.padding(top = 8.dp)) }
        }
    }
}
