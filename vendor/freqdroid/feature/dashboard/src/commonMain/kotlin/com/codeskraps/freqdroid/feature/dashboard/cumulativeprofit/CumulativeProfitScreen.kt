package com.codeskraps.freqdroid.feature.dashboard.cumulativeprofit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.EDGE_WINDOW
import com.codeskraps.freqdroid.domain.model.EdgeMetric
import com.codeskraps.freqdroid.feature.common.ui.CumulativeProfitChart
import com.codeskraps.freqdroid.feature.common.ui.EdgeChart
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.RangeSelector
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.cumulativeSpan
import com.codeskraps.freqdroid.feature.dashboard.insights.FillOrScroll
import com.codeskraps.freqdroid.feature.dashboard.insights.MinChartHeight
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.EquityAxisWidth
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.LowerPartWeight
import kotlin.math.roundToInt

/** Room for the Edge line's labels and time axis, as Equity's lower chart. */
private val MinEdgeHeight = 90.dp

/**
 * Stats → Cumulative: the closed profit adding up, and under it the Edge panel. Laid out as
 * Equity: both charts share the height by weight with a least height each ([FillOrScroll] scrolls
 * below that), start their plot at [EquityAxisWidth], and the range selector under both windows both.
 */
@Composable
internal fun CumulativeProfitPage(viewModel: CumulativeProfitViewModel) {
    val state by viewModel.state.collectAsState()
    val padding = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + LocalBottomBarPadding.current)

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize().then(padding))
        state.points.isEmpty() -> {
            Box(Modifier.fillMaxSize().then(padding), contentAlignment = Alignment.Center) {
                Text("No closed trades", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> FillOrScroll(padding) {
            val end = (state.windowEnd + 1).coerceAtMost(state.points.size)
            val shown = state.points.subList(state.windowStart, end)
            // One time axis for both charts, so the Edge line's points sit under the trades'.
            val span = remember(shown, state.visibleOpenProjection) {
                cumulativeSpan(shown, withProjection = state.visibleOpenProjection != null)
            }
            CumulativeProfitChart(
                points = shown,
                openProjection = state.visibleOpenProjection,
                minLeft = EquityAxisWidth,
                span = span,
                modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = MinChartHeight)
            )
            // As Equity's lower part, so "Edge" is where "Below its peak" is.
            Column(Modifier.fillMaxWidth().weight(LowerPartWeight)) {
                EdgePanel(
                    state, span, viewModel::setEdgeMetric,
                    Modifier.fillMaxWidth().weight(1f).heightIn(min = MinEdgeHeight)
                )
            }
            RangeSelector(
                totalCount = state.points.size,
                windowStart = state.windowStart,
                windowEnd = state.windowEnd,
                onWindowChange = { s, e -> viewModel.setWindow(s, e) },
                preview = remember(state.points) { state.points.map { it.cumProfit } },
                times = remember(state.points) { state.points.map { it.timestampMs } },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)
            )
        }
    }
}

/**
 * Under the cumulative chart, as Equity's "Below its peak": its title, a chip per [EdgeMetric],
 * and the metric over the last [EDGE_WINDOW] closed trades at each point.
 * [modifier] is the chart's.
 */
@Composable
private fun EdgePanel(state: CumulativeProfitState, span: LongRange?, onMetric: (EdgeMetric) -> Unit, modifier: Modifier) {
    val metric = state.edgeMetric
    Text(
        text = "Edge · last $EDGE_WINDOW closed trades",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EdgeMetric.entries.forEach { m ->
            SelectorChip(
                text = m.label,
                selected = m == metric,
                onClick = { onMetric(m) },
                modifier = Modifier.weight(1f),
                fillWidth = true
            )
        }
    }
    val values = state.edge[metric]
    if (state.closedInScope < EDGE_WINDOW || values == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "Needs $EDGE_WINDOW closed trades: ${state.closedInScope} so far.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    val end = (state.windowEnd + 1).coerceAtMost(values.size)
    val shown = values.subList(state.windowStart, end)
    val format: (Double) -> String = { v -> formatEdge(metric, v, state) }
    EdgeChart(
        values = shown,
        timestamps = state.points.subList(state.windowStart, end).map { it.timestampMs },
        span = span,
        breakEven = metric.breakEven,
        breakEvenLabel = breakEvenLabel(metric, state),
        format = format,
        description = "${metric.label} over the last $EDGE_WINDOW closed trades" +
            (shown.lastOrNull { it != null }?.let { ", at the end ${format(it)}" } ?: ""),
        minLeft = EquityAxisWidth,
        modifier = modifier
    )
}

private val EdgeMetric.label: String
    get() = when (this) {
        EdgeMetric.WIN_RATE -> "Win rate"
        EdgeMetric.PROFIT_FACTOR -> "Profit factor"
        EdgeMetric.PER_TRADE -> "Per trade"
    }

private fun breakEvenLabel(metric: EdgeMetric, state: CumulativeProfitState): String = when (metric) {
    EdgeMetric.WIN_RATE -> "50% won"
    EdgeMetric.PROFIT_FACTOR -> "Break-even 1.00"
    EdgeMetric.PER_TRADE -> if (state.edgeInPercent) "0% per trade" else "0 per trade"
}

private fun formatEdge(metric: EdgeMetric, v: Double, state: CumulativeProfitState): String = when (metric) {
    EdgeMetric.WIN_RATE -> "${v.roundToInt()}%"
    EdgeMetric.PROFIT_FACTOR -> fmt2(v)
    EdgeMetric.PER_TRADE -> if (state.edgeInPercent) "${fmt2(v)}%" else fmtMoney(v, state.edgeCurrency)
}
