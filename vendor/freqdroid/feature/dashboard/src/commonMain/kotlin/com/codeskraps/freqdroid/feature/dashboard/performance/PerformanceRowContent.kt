package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.ClosedTradeCard
import com.codeskraps.freqdroid.feature.common.ui.CumulativeProfitChart
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SummaryLine
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.ui.fmtPctMoney
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.formatDuration
import com.codeskraps.freqdroid.feature.dashboard.general.exitEfficiencyLines
import com.codeskraps.freqdroid.feature.dashboard.stats.periodLabel

private val ChartHeight = 220.dp

/**
 * Stats → Performance → a row: a pair, an entry tag, an exit reason or a mix tag, in the scope and
 * period Stats had when it was opened. Its cumulative profit over time (flat while it doesn't
 * trade), its stats, and its closed trades, each opening the trade. A pair's has its chart in the bar.
 */
@Composable
fun PerformanceRowContent(route: AppRoute.PerformanceRow) {
    val viewModel = rememberViewModel<PerformanceRowViewModel>()
    LaunchedEffect(route) { viewModel.load(route) }
    val state by viewModel.state.collectAsState()
    val navigator = LocalAppNavigator.current

    val isBacktest = LocalBacktest.current != null
    val isPair = route.tab == PerformanceTab.PERFORMANCE
    // The pair's chart: on the row's bot, or the bot of its latest trade when it spans bots.
    val chartBot = route.botId ?: state.closed.firstOrNull()?.botId
    val scope = route.botId?.let { state.botNames[it] } ?: "All bots"
    val period = StatsPeriod.decode(route.period).let { if (it == StatsPeriod.All) (if (isBacktest) "Whole run" else "All time") else periodLabel(it) }
    ProvideChrome(
        ScreenChrome(
            title = route.label,
            subtitle = listOf(route.tab.what, scope, period).joinToString(" · "),
            titleIsPair = isPair,
            items = if (isPair && chartBot != null) listOf(
                ChromeAction(ChromeIcon.Chart, "Chart", onClick = { navigator.push(AppRoute.Chart(chartBot, route.label)) })
            ) else emptyList()
        )
    )

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
        state.stats == null -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Text("No closed trades for this in the app's cache yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp + LocalBottomBarPadding.current)
        ) {
            item {
                CumulativeProfitChart(
                    points = state.points,
                    openProjection = state.openProjection,
                    modifier = Modifier.fillMaxWidth().height(ChartHeight).padding(horizontal = 16.dp)
                )
                if (state.openCount > 0) {
                    Text(
                        text = "Dashed: with the ${openTrades(state.openCount)} closed now",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            item {
                RowStatsLines(state.stats!!, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            item {
                Text(
                    text = "Closed trades",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
                )
            }
            val spansBots = route.botId == null && state.closed.map { it.botId }.distinct().size > 1
            items(state.closed, key = { "${it.botId}:${it.tradeId}" }) { trade ->
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ClosedTradeCard(
                        trade = trade,
                        onClick = { navigator.push(AppRoute.TradeDetail(trade.botId, trade.tradeId)) },
                        botName = if (spansBots) state.botNames[trade.botId] else null
                    )
                }
            }
        }
    }
}

/** What the rows of the tab are, for the bar's second line. */
private val PerformanceTab.what: String
    get() = when (this) {
        PerformanceTab.PERFORMANCE -> "Pair"
        PerformanceTab.ENTRIES -> "Entry tag"
        PerformanceTab.EXITS -> "Exit reason"
        PerformanceTab.MIX_TAG -> "Mix tag"
    }

/**
 * A row's stats: trades and win rate, profit, gross profit and loss, best and worst trade, time
 * held, exits, streaks, and the last close.
 */
@Composable
internal fun RowStatsLines(stats: RowStats, modifier: Modifier = Modifier) {
    val zone = rememberDisplayTimeZone()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SummaryLine("Trades", "${stats.count} (${stats.wins} won, ${fmt2(stats.winRatePct)}%)")
        if (stats.shorts > 0) SummaryLine("Long / Short", "${stats.longs} / ${stats.shorts}")
        SummaryLine("Profit", fmtAmount2(stats.profitAbs, signed = true), color(stats.profitAbs))
        SummaryLine("Gross profit", fmtAmount2(stats.grossProfit, signed = true), ColorProfit)
        SummaryLine("Gross loss", fmtAmount2(-stats.grossLoss), ColorLoss)
        SummaryLine("Avg profit per trade", fmtPctMoney(stats.avgProfitPct, stats.profitAbs / stats.count, quoteCurrency(stats.best.pair)), color(stats.avgProfitPct))
        SummaryLine("Best trade", tradeLine(stats.best), color(stats.best.profitAbs))
        SummaryLine("Worst trade", tradeLine(stats.worst), color(stats.worst.profitAbs))
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        SummaryLine("Avg duration W / L", "${held(stats.avgHeldWinMs)} / ${held(stats.avgHeldLossMs)}")
        stats.exits?.let { e -> exitEfficiencyLines(e).forEach { (label, value) -> SummaryLine(label, value) } }
        SummaryLine(
            "Current streak",
            stats.streaks.current.let { if (it >= 0) wins(it) else losses(-it) },
            if (stats.streaks.current >= 0) ColorProfit else ColorLoss
        )
        SummaryLine("Longest streaks", "${wins(stats.streaks.longestWin)} / ${losses(stats.streaks.longestLoss)}")
        stats.lastClose?.let { SummaryLine("Last closed", formatBotTime(it, zone)) }
    }
}

private fun color(v: Double) = if (v >= 0) ColorProfit else ColorLoss
private fun tradeLine(t: Trade) = fmtPctMoney(t.profitRatio * 100, t.profitAbs, quoteCurrency(t.pair))
private fun held(ms: Long?) = when {
    ms == null -> "–"
    ms < 60_000L -> "<1m"
    else -> formatDuration(ms)
}
private fun wins(n: Int) = if (n == 1) "1 win" else "$n wins"
private fun losses(n: Int) = if (n == 1) "1 loss" else "$n losses"
private fun openTrades(n: Int) = if (n == 1) "open trade" else "$n open trades"
