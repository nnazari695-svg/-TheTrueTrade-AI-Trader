package com.codeskraps.freqdroid.feature.backtest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SheetButton

/** The candles a backtest server has, and downloading more to it. It's followed here and in the Backtest tab. */
@Composable
fun BacktestCandlesContent(route: AppRoute.BacktestCandles) {
    val viewModel = rememberViewModel<BacktestCandlesViewModel>()
    LaunchedEffect(route.serverId) { viewModel.open(route.serverId) }
    val state by viewModel.state.collectAsState()

    ProvideChrome(ScreenChrome(title = "Candles", subtitle = state.server?.name))

    val store = state.store
    if (store == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            val error = state.loadError
            if (error == null) {
                FreqDroidSpinner()
                Note("Asking the server which candles it has…")
            } else {
                Text("Couldn't get the server's candles", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onClick = viewModel::load) { Text("Retry") }
            }
        }
        return
    }

    // Not a form full of red before anything was tried.
    var tried by rememberSaveable { mutableStateOf(false) }
    val byPair = remember(store) { store.stored.groupBy({ it.pair }, { it.timeframe }).toList().sortedBy { it.first } }
    var listed by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "there") {
                Section("On the server", Modifier.padding(top = 16.dp)) {
                    if (byPair.isEmpty()) Note("No candles yet.")
                    else Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = if (listed) "Hide" else "Show") { listed = !listed }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${if (byPair.size == 1) "1 pair" else "${byPair.size} pairs"} · ${store.timeframes.joinToString(", ")}",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)
                        )
                        Icon(if (listed) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                    }
                }
            }
            if (listed) items(byPair, key = { "pair:${it.first}" }) { (pair, timeframes) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pair, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Note(timeframes.sortedBy { timeframeMinutes(it) ?: Int.MAX_VALUE }.joinToString(", "))
                }
            }
            if (store.canDownload) item(key = "form") {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Form(state, store, state.problems.takeIf { tried } ?: CandleProblems(), viewModel)
                }
            } else item(key = "old") {
                Note("Downloading from the app: ${ApiFeature.DOWNLOAD_DATA.requirement.replaceFirstChar { it.lowercase() }}. On the server, freqtrade download-data does it.")
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.progress?.let { DownloadProgressView(it, viewModel::dismiss) }
            // A refresh that failed; the form is still there.
            val error = state.startError ?: state.loadError ?: "Something above needs a look.".takeIf { tried && !state.problems.none }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            if (store.canDownload) SheetButton(
                text = "Download",
                isLoading = state.starting,
                enabled = state.progress !is DownloadProgress.Running,
                onClick = {
                    tried = true
                    viewModel.start()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(state: BacktestCandlesState, store: CandleStore, problems: CandleProblems, viewModel: BacktestCandlesViewModel) {
    val form = state.form
    Section("Pairs") {
        OutlinedTextField(
            value = form.pairs,
            onValueChange = { text -> viewModel.edit { it.copy(pairs = text) } },
            label = { Text("Pairs") },
            supportingText = { Text(problems.pairs ?: if (store.futures) "Like BTC/USDT:USDT, with a comma or a space between them" else "Like BTC/USDT, with a comma or a space between them") },
            isError = problems.pairs != null,
            minLines = 2, maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )
        var picking by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (store.pairs.isNotEmpty()) TextButton(onClick = viewModel::fillFromStore) { Text("The server's") }
            if (state.bots.isNotEmpty()) TextButton(onClick = { picking = true }) { Text("A bot's") }
        }
        if (picking) ChoiceSheet("Fill in a bot's pairs", state.bots.map { it.id.toString() to it.name }, selected = null, onDismiss = { picking = false }) { id ->
            picking = false
            state.bots.firstOrNull { it.id.toString() == id }?.let(viewModel::fillFrom)
        }
        state.fillNote?.let { Note(it) }
    }
    Section("Timeframes") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            store.timeframeChoices().forEach { timeframe ->
                val picked = timeframe in form.timeframes
                FilterChip(selected = picked, label = { Text(timeframe) }, onClick = {
                    viewModel.edit { it.copy(timeframes = if (picked) it.timeframes - timeframe else it.timeframes + timeframe) }
                })
            }
        }
        problems.timeframes?.let { Problem(it) }
    }
    Section("Dates") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // "All" would be FreqTrade's 30 days for a new pair.
            DateRange.entries.filter { it != DateRange.ALL }.forEach { range ->
                FilterChip(selected = form.range == range, onClick = { viewModel.edit { it.copy(range = range) } }, label = { Text(range.label) })
            }
        }
        if (form.range == DateRange.DATES) {
            SideBySide {
                DateField("From", form.fromMs, null, Modifier.weight(1f)) { viewModel.edit { f -> f.copy(fromMs = it) } }
                DateField("Up to", form.toMs, "Now", Modifier.weight(1f)) { viewModel.edit { f -> f.copy(toMs = it) } }
            }
            problems.dates?.let { Problem(it) }
        }
        Note(
            "The server downloads them" + (if (store.exchange.isBlank()) "" else " from ${store.exchange}") + ", and keeps the ones it has." +
                // From the last candle on, whatever the start.
                if (store.canPrepend) "" else " This FreqTrade only adds newer candles to a pair it has, not older ones."
        )
    }
}

@Composable
private fun Problem(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

/** The download a server is running, or how it ended. FreqTrade has no way to stop one. */
@Composable
internal fun DownloadProgressView(progress: DownloadProgress, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (progress) {
            is DownloadProgress.Running -> {
                Text("Downloading candles", style = MaterialTheme.typography.titleSmall)
                if (progress.progress > 0.0) LinearProgressIndicator(progress = { progress.progress.toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Note(downloadText(progress))
            }
            is DownloadProgress.Finished -> Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Candles downloaded", style = MaterialTheme.typography.titleSmall)
                    if (progress.missing.isNotEmpty()) Problem(missingText(progress))
                }
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
            is DownloadProgress.Failed -> {
                Text("The download failed", style = MaterialTheme.typography.titleSmall)
                Problem(progress.message)
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

internal fun downloadText(running: DownloadProgress.Running): String {
    if (running.unreachable) return "The server doesn't answer. The download may be running on; still trying."
    return listOfNotNull(
        "Older candles".takeIf { running.earlier },
        running.step.removePrefix("Downloading ").removeSuffix("data...").ifBlank { "Starting" },
        "${(running.progress * 100).toInt()}%".takeIf { running.progress > 0.0 }
    ).joinToString(" · ")
}

internal fun missingText(finished: DownloadProgress.Finished): String {
    val all = finished.missing.groupBy({ it.pair }, { it.timeframe }).map { (pair, timeframes) -> "$pair (${timeframes.joinToString(", ")})" }
    val more = if (all.size > SHOWN_MISSING) " and ${all.size - SHOWN_MISSING} more" else ""
    return "Not there: ${all.take(SHOWN_MISSING).joinToString(", ")}$more. The exchange may not have them; the server's log says why."
}

private const val SHOWN_MISSING = 5
