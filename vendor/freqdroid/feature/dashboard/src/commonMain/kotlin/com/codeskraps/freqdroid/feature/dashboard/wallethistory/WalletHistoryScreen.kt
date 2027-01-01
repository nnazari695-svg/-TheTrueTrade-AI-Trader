package com.codeskraps.freqdroid.feature.dashboard.wallethistory

import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.RangeSelector
import com.codeskraps.freqdroid.feature.common.ui.UnderwaterChart
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import androidx.compose.foundation.layout.heightIn
import com.codeskraps.freqdroid.feature.dashboard.insights.FillOrScroll
import com.codeskraps.freqdroid.feature.dashboard.insights.MinChartHeight

/** Both charts' room for their labels, so a time is at the same place in each. */
internal val EquityAxisWidth = 40.dp

/** Room for three labels and the time axis: [MinChartHeight] by the two charts' weights. */
internal val MinUnderwaterHeight = 63.dp

/**
 * Equity's and Cumulative's split: the top chart takes weight 1 and everything under it but the
 * range selector (the lower chart's title, chart and notes) this, so the title is at the same
 * height on both pages whatever each puts under it.
 */
internal const val LowerPartWeight = 0.45f

/** Stats → Equity: each bot's balance over time, and under it how far below its peak it was. */
@Composable
internal fun WalletHistoryPage(viewModel: WalletHistoryViewModel) {
    val state by viewModel.state.collectAsState()
    val seedColor = MaterialTheme.colorScheme.primary

    LifecycleResumeEffect(seedColor) {
        viewModel.startAutoSync(seedColor)
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    val padding = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + LocalBottomBarPadding.current)
    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize().then(padding))
        state.error != null -> {
            Box(Modifier.fillMaxSize().then(padding), contentAlignment = Alignment.Center) {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
            }
        }
        state.series.isEmpty() -> {
            Box(Modifier.fillMaxSize().then(padding), contentAlignment = Alignment.Center) {
                Text(
                    if (state.unsupportedReason != null) {
                        "${state.unsupportedReason}: ${state.unsupportedBots.joinToString(", ")}"
                    } else {
                        "No wallet history yet"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
        else -> FillOrScroll(padding) {
            val windowStartMs = state.windowStartMs
            val windowEndMs = state.windowEndMs

            WalletHistoryChart(
                series = state.series,
                captureStartMs = state.captureStartMs,
                stakeCurrency = state.stakeCurrency,
                windowStartMs = windowStartMs,
                windowEndMs = windowEndMs,
                minLeft = EquityAxisWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = MinChartHeight)
            )
            Column(Modifier.fillMaxWidth().weight(LowerPartWeight)) {
                if (windowStartMs != null && windowEndMs != null) {
                    BelowPeak(
                        state.series, windowStartMs, windowEndMs,
                        Modifier.fillMaxWidth().weight(1f).heightIn(min = MinUnderwaterHeight)
                    )
                }
                state.unsupportedReason?.let { reason ->
                    Text(
                        text = "Not shown (${reason.removePrefix("Requires ")}): " +
                            state.unsupportedBots.joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (state.timestamps.size > 1) {
                RangeSelector(
                    totalCount = state.timestamps.size,
                    windowStart = state.windowStart,
                    windowEnd = state.windowEnd,
                    onWindowChange = { s, e -> viewModel.setWindow(s, e) },
                    preview = remember(state.series, state.timestamps) {
                        totalBalance(state.series, state.timestamps)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(48.dp)
                )
            }
        }
    }
}

/** How far below its peak each balance was, with its title, under Equity's line; [modifier] is the chart's. */
@Composable
internal fun BelowPeak(series: List<WalletSeries>, fromMs: Long, toMs: Long, modifier: Modifier) {
    Text(
        text = "Below its peak",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
    UnderwaterChart(series = series, windowStartMs = fromMs, windowEndMs = toMs, minLeft = EquityAxisWidth, modifier = modifier)
}

/**
 * The bots' balance added up at each of [timestamps] (sorted), for the range selector's preview:
 * each bot counts its latest point at or before the time, nothing before its first one.
 */
internal fun totalBalance(series: List<WalletSeries>, timestamps: List<Long>): List<Double> {
    val cursors = IntArray(series.size) { -1 }
    return timestamps.map { t ->
        var total = 0.0
        series.forEachIndexed { i, s ->
            while (cursors[i] + 1 < s.points.size && s.points[cursors[i] + 1].timestampMs <= t) cursors[i]++
            if (cursors[i] >= 0) total += s.points[cursors[i]].totalQuote
        }
        total
    }
}
