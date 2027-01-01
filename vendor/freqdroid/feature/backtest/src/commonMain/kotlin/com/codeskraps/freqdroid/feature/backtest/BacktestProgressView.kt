package com.codeskraps.freqdroid.feature.backtest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.BacktestRef
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct

/** What bots are called, by id. */
internal val List<Bot>.names: Map<Long, String> get() = associate { it.id to it.name }

/**
 * The backtest a server is running, with a Stop; or how it ended, with a way to the result ([onOpen]), beside the
 * bot whose setup it ran when that's one of [bots].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BacktestProgressView(
    progress: BacktestProgress, bots: Map<Long, String>, onStop: () -> Unit, onOpen: (AppRoute) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (progress) {
            is BacktestProgress.Running -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Title(progress.strategy.ifBlank { "A backtest is running" }, Modifier.weight(1f))
                    OutlinedButton(onClick = onStop, enabled = !progress.stopping) { Text(if (progress.stopping) "Stopping…" else "Stop") }
                }
                if (progress.progress > 0.0) LinearProgressIndicator(progress = { progress.progress.toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Note(runningText(progress))
            }
            is BacktestProgress.Finished -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Title(progress.strategy, Modifier.weight(1f))
                    progress.profit?.let {
                        Text(fmtSignedPct(it * 100), style = MaterialTheme.typography.titleSmall, color = if (it >= 0) ColorProfit else ColorLoss)
                    }
                }
                val key = progress.key
                Note(if (key != null) "Finished." else "Finished, but this server is set not to save backtests, so it can't be opened.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (key != null) {
                        val result = { onOpen(AppRoute.BacktestResult(key.serverId, key.filename, key.strategy)) }
                        val bot = progress.botId?.let { id -> bots[id]?.let { id to it } }
                        if (bot != null) {
                            val (id, name) = bot
                            FilledTonalButton(onClick = {
                                onOpen(AppRoute.BacktestCompare(listOf(BacktestRef(key.serverId, key.filename, key.strategy)), id))
                            }) { Text("Compare with $name", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            TextButton(onClick = result) { Text("Open result") }
                        } else FilledTonalButton(onClick = result) { Text("Open result") }
                    }
                    TextButton(onClick = onDismiss) { Text("Dismiss") }
                }
            }
            is BacktestProgress.Failed -> {
                Title(if (progress.strategy.isBlank()) "The backtest failed" else "${progress.strategy} failed")
                Text(progress.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
            is BacktestProgress.Stopped -> Row(verticalAlignment = Alignment.CenterVertically) {
                Title(if (progress.strategy.isBlank()) "Stopped" else "${progress.strategy} stopped", Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

/** What it's doing, in words, with how far it is. FreqTrade's step names are for its log. */
internal fun runningText(running: BacktestProgress.Running): String {
    if (running.unreachable) return "The server doesn't answer. The backtest may be running on; still trying."
    val step = when (running.step) {
        "", "startup" -> "Starting"
        "dataload" -> "Loading candles"
        "analyze" -> "Working out indicators"
        "convert" -> "Preparing the candles"
        "backtest" -> "Backtesting"
        else -> running.step.replaceFirstChar { it.uppercase() }
    }
    return listOfNotNull(
        step,
        "${(running.progress * 100).toInt()}%".takeIf { running.progress > 0.0 },
        when (running.trades) {
            0 -> null
            1 -> "1 trade"
            else -> "${running.trades} trades"
        }
    ).joinToString(" · ")
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
