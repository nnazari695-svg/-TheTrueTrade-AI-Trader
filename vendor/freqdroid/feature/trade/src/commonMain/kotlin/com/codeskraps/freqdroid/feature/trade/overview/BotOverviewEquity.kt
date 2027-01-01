package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import com.codeskraps.freqdroid.domain.model.WalletPoint

/** Equity, Cumulative and Balance, as the chips are named on Stats. */
@Composable
internal fun ChartSelector(selected: OverviewChart, onSelect: (OverviewChart) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OverviewChart.entries.forEach { chart ->
            SelectorChip(text = chart.label, selected = selected == chart, onClick = { onSelect(chart) })
        }
    }
}

internal val CHART_HEIGHT = 220.dp

/**
 * Stats' Equity chart for this bot, cut to the selected period: the period's wallet history,
 * with the x axis from the period's start (or the history's first point, if that's later; see
 * [equityWindowStartMs]) to the balance now (dashed from the last recorded point; see
 * [equityPoints]), and the bot's starting balance as a dashed level, both in the bot's [color].
 */
@Composable
internal fun EquitySection(
    state: BotOverviewState,
    color: Color,
    periodPoints: List<WalletPoint>,
    cutoffMs: Long,
    modifier: Modifier
) {
    val history = state.walletHistory
    // The starting balance is the whole history's first value, whatever the period.
    val startingBalance = history?.points?.firstOrNull()?.totalQuote
    val windowStartMs = periodPoints.firstOrNull()?.let {
        equityWindowStartMs(
            cutoffMs = cutoffMs,
            historyStartMs = history?.points?.minOfOrNull { p -> p.timestampMs },
            firstPointMs = it.timestampMs
        )
    }
    val recordedUntilMs = history?.points?.lastOrNull()?.timestampMs
    val endsLive = recordedUntilMs != null && periodPoints.lastOrNull()?.let { it.timestampMs > recordedUntilMs } == true
    val series = remember(periodPoints, endsLive, startingBalance, color) {
        listOf(WalletSeries(label = "Bot", color = color, points = periodPoints.map {
            WalletChartPoint(it.timestampMs, it.totalQuote)
        }, startingBalance = startingBalance, endsLive = endsLive))
    }
    when {
        history == null && state.isLoading -> Box(modifier, contentAlignment = Alignment.Center) {
            FreqDroidSpinner()
        }
        // One point is drawn as a dot, as on Stats.
        periodPoints.isEmpty() -> ChartOrMessage(
            message = history?.unsupportedReason?.takeIf { history.points.isEmpty() }
                ?: "No wallet history in this period",
            modifier = modifier
        ) {}
        else -> WalletHistoryChart(
            series = series,
            captureStartMs = history?.captureStartMs,
            stakeCurrency = history?.stakeCurrency.orEmpty(),
            windowStartMs = windowStartMs,
            windowEndMs = periodPoints.last().timestampMs,
            modifier = modifier
        )
    }
}

/** [content], or [message] centred where the chart would be. */
@Composable
internal fun ChartOrMessage(message: String?, modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (message == null) {
            content()
        } else {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}
