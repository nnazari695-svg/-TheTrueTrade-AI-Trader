package com.codeskraps.freqdroid.feature.dashboard.profitovertime

import androidx.compose.foundation.layout.PaddingValues
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.ProfitBucketRow
import com.codeskraps.freqdroid.feature.common.ui.drawProfitBucketChart
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun ProfitOverTimePage(viewModel: ProfitOverTimeViewModel) {
    val state by viewModel.state.collectAsState()

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        when {
            state.isLoading -> {
                FreqDroidSpinner(Modifier.fillMaxSize())
            }
            else -> {
                ProfitContent(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ProfitContent(
    state: ProfitOverTimeState,
    viewModel: ProfitOverTimeViewModel
) {
    val nonEmpty = state.hasTrades

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {

        // ── Chip rows: 16 dp in, as the table under them and the other Stats pages ──
        item {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BucketPeriod.entries.forEach { period ->
                        SelectorChip(
                            text = period.label,
                            selected = state.period == period,
                            onClick = { viewModel.setPeriod(period) },
                            modifier = Modifier.weight(1f),
                            fillWidth = true
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BucketMode.entries.forEach { mode ->
                        SelectorChip(
                            text = when (mode) {
                                BucketMode.ABSOLUTE -> "Absolute"
                                BucketMode.RELATIVE -> "Relative %"
                            },
                            selected = state.mode == mode,
                            onClick = { viewModel.setMode(mode) },
                            modifier = Modifier.weight(1f),
                            fillWidth = true
                        )
                    }
                }
            }
        }

        // ── Chart ─────────────────────────────────────────────────────────────
        item {
            if (!nonEmpty) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No closed trades", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                ProfitBucketChart(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
        }

        // ── Table header ──────────────────────────────────────────────────────
        item {
            ProfitBucketRow(
                label = state.period.label,
                profitAbs = "Profit",
                profitPct = "Profit %",
                trades = "Trades",
                isHeader = true,
                profitColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
        }

        // ── Table rows (reversed: newest first) ───────────────────────────────
        items(state.buckets.reversed()) { bucket ->
            val color = when {
                bucket.tradeCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                bucket.profitAbs >= 0 -> ColorProfit
                else -> ColorLoss
            }
            ProfitBucketRow(
                label = bucket.label,
                profitAbs = if (bucket.tradeCount == 0) fmtAmount2(0.0) else fmtAmount2(bucket.profitAbs),
                profitPct = when {
                    bucket.tradeCount == 0 -> "0.00%"
                    // Until FreqTrade's balance for the bots in view is known.
                    else -> bucket.profitPct?.let { "${fmt2(it)}%" } ?: "–"
                },
                trades = bucket.tradeCount.toString(),
                isHeader = false,
                profitColor = color
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** The profit per day, week or month as bars, with the trade count over them. */
@Composable
internal fun ProfitBucketChart(state: ProfitOverTimeState, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val barColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val barBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    val yAxisSuffix = if (state.mode == BucketMode.RELATIVE) "%" else ""

    Canvas(modifier = modifier) {
        drawProfitBucketChart(
            buckets = state.buckets,
            mode = state.mode,
            yAxisSuffix = yAxisSuffix,
            textMeasurer = textMeasurer,
            onSurfaceVariant = onSurfaceVariant,
            gridColor = gridColor,
            barColor = barColor,
            barBorderColor = barBorderColor
        )
    }
}

internal val BucketPeriod.label: String
    get() = when (this) {
        BucketPeriod.DAY -> "Day"
        BucketPeriod.WEEK -> "Week"
        BucketPeriod.MONTH -> "Month"
    }
