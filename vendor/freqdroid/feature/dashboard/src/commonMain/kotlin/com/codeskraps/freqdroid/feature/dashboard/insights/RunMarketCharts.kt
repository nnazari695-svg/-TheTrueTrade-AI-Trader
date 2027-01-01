package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.RangeSelector
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.dashboard.wallethistory.EquityAxisWidth

/** The market's line, beside the backtest's in the accent colour. */
private val marketColor: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/**
 * The market over a backtest and, under it on the same dates, what the backtest made: both in
 * percent of what they were where the part picked in the selector begins. [chartHeight] is each one's.
 */
@Composable
internal fun RunMarketCharts(state: RunMarketState, onWindowChange: (Int, Int) -> Unit, chartHeight: Dp, modifier: Modifier = Modifier) {
    val market = state.marketChange ?: return
    Column(modifier) {
        ChangeChart("Market", market, fmtSignedPct(market.pct), marketColor, chartHeight)
        state.profit?.let { profit ->
            ChangeChart(
                "Backtest", profit, "${fmtSignedPct(profit.pct)} (${signedMoney(profit.amount, state.stakeCurrency)})",
                MaterialTheme.colorScheme.primary, chartHeight, Modifier.padding(top = 12.dp)
            )
        }
        RangeSelector(
            totalCount = state.market.size,
            windowStart = state.windowStart,
            windowEnd = state.windowEnd,
            onWindowChange = onWindowChange,
            preview = remember(state.market) { state.market.map { it.totalQuote } },
            times = remember(state.market) { state.market.map { it.timestampMs } },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)
        )
    }
}

/** [change]'s line under its name and how far it went, [figure]. */
@Composable
private fun ChangeChart(title: String, change: ChangeOver, figure: String, color: Color, height: Dp, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(figure, style = MaterialTheme.typography.bodyMedium, color = profitColor(change.pct))
        }
        WalletHistoryChart(
            series = listOf(WalletSeries(title, color, change.points)),
            captureStartMs = null,
            stakeCurrency = "",
            windowStartMs = change.points.first().timestampMs,
            windowEndMs = change.points.last().timestampMs,
            minLeft = EquityAxisWidth,
            zeroLine = true,
            areAmounts = false,
            modifier = Modifier.fillMaxWidth().height(height)
        )
    }
}

/** The grid card: both lines in one chart, over the Stats period whatever the page's selector is on. */
@Composable
internal fun RunMarketPreview(page: RunMarketState, modifier: Modifier) {
    val state = remember(page) { page.overPeriod() }
    val market = state.marketChange ?: return
    val lines = listOfNotNull(
        WalletSeries("Market ${fmtSignedPct(market.pct)}", marketColor, market.points),
        state.profit?.let { WalletSeries("Backtest ${fmtSignedPct(it.pct)}", MaterialTheme.colorScheme.primary, it.points) }
    )
    WalletHistoryChart(
        series = lines,
        captureStartMs = null,
        stakeCurrency = "",
        windowStartMs = market.points.first().timestampMs,
        windowEndMs = market.points.last().timestampMs,
        zeroLine = true,
        areAmounts = false,
        modifier = modifier
    )
}
