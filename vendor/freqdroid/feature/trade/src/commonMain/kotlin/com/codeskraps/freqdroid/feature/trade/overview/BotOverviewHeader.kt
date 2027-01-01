package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.openProfitRatioOf
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.OverviewStatRow
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.formatAgo

@Composable
internal fun StalledBanner(lastProcessTs: Long?) {
    val since = lastProcessTs?.let { " (last loop ${formatAgo(it * 1000L)})" }.orEmpty()
    Text(
        text = "Bot stalled: running, but its main loop hasn't run for over " +
            "${BotHealth.STALL_THRESHOLD_MS / 60_000} minutes$since. Check the bot's logs.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
internal fun BalanceHeader(state: BotOverviewState) {
    val balance = state.balance.total
    val upnl = state.openTrades.sumOf { it.profitAbs }
    val upnlColor = if (upnl >= 0) ColorProfit else ColorLoss
    // Over the open trades' stakes, as FreqUI (and so the Bots card's Open profit) has it.
    val upnlPct = state.openTrades.takeIf { it.isNotEmpty() }?.let { openProfitRatioOf(it) * 100 }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "Balance",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (state.balanceLoaded) fmtAmount2(balance) else "—",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "uPnL",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = fmtAmount2(upnl, signed = true),
                style = MaterialTheme.typography.headlineMedium,
                color = upnlColor,
                fontWeight = FontWeight.Bold
            )
            if (upnlPct != null) {
                Text(
                    text = fmtSignedPct(upnlPct),
                    style = MaterialTheme.typography.bodyMedium,
                    color = upnlColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * The open trades' total if every stoploss hit now ([stoplossOutcome]), and its share of
 * [balance]. "Locked at stoploss" when trailing stops keep it in profit. Hidden with nothing to
 * count.
 */
@Composable
internal fun StoplossOutcomeRow(openTrades: List<Trade>, balance: Double) {
    val outcome = remember(openTrades) { stoplossOutcome(openTrades) } ?: return
    val sign = if (outcome >= 0) "+" else ""
    val pct = if (balance > 0.0) " ($sign${fmt2(outcome / balance * 100)}%)" else ""
    OverviewStatRow(
        label = if (outcome >= 0) "Locked at stoploss" else "At stoploss",
        value = "${fmtAmount2(outcome, signed = true)}$pct",
        valueColor = if (outcome >= 0) ColorProfit else ColorLoss
    )
}

@Composable
internal fun PeriodSelector(
    selected: OverviewPeriod,
    onSelected: (OverviewPeriod) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OverviewPeriod.entries.forEach { period ->
            SelectorChip(
                text = period.label,
                selected = selected == period,
                onClick = { onSelected(period) },
                modifier = Modifier.weight(1f),
                fillWidth = true
            )
        }
    }
}

@Composable
internal fun PeriodStats(state: BotOverviewState, periodClosedTrades: List<Trade>) {
    val startingBalance = state.balance.startingCapital
    val stats = remember(periodClosedTrades, startingBalance) {
        computePeriodStats(periodClosedTrades, startingBalance)
    }
    val total = stats.total
    val wins = stats.wins
    val pnl = stats.pnl
    val winRate = stats.winRatePct
    val roe = stats.roePct

    val pnlColor = if (pnl >= 0) ColorProfit else ColorLoss

    OverviewStatRow(
        label = "Win Rate",
        value = if (total > 0) "$wins / $total (${fmt2(winRate)}%)" else "0 / 0"
    )

    OverviewStatRow(label = "Profit factor", value = stats.profitFactor?.let { fmt2(it) } ?: "—")

    OverviewStatRow(
        label = "Closed PnL",
        value = fmtAmount2(pnl, signed = true),
        valueColor = pnlColor
    )

    OverviewStatRow(
        label = "ROE",
        value = if (roe == null) "—" else "${if (roe >= 0) "+" else ""}${fmt2(roe)}%",
        valueColor = when {
            roe == null -> MaterialTheme.colorScheme.onSurface
            roe >= 0 -> ColorProfit
            else -> ColorLoss
        }
    )
}

@Composable
internal fun PerformanceSection(
    periodClosedTrades: List<Trade>,
    openTrades: List<Trade>,
    startingBalance: Double
) {
    // FreqTrade's own formulas over the period, so ALL matches Stats → Summary.
    val metrics = remember(periodClosedTrades, openTrades, startingBalance) {
        computeTradeMetrics(periodClosedTrades, openTrades, startingBalance)
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = "Performance",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PerformanceItem(
                label = "Sharpe",
                value = metrics?.let { fmt2(it.sharpe) } ?: "—"
            )
            PerformanceItem(
                label = "Sortino",
                value = metrics?.let { fmt2(it.sortino) } ?: "—"
            )
            PerformanceItem(
                label = "Drawdown",
                value = metrics?.let { "${fmt2(it.maxDrawdownPct)}%" } ?: "—",
                valueColor = if (metrics != null && metrics.maxDrawdownPct > 0) ColorLoss
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun PerformanceItem(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
    }
}
