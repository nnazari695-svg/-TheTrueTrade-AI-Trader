package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestSetupCard
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestReportCard
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.feature.common.ui.DirectionFilterRow
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/** From this width the cards are in two columns. */
private val TwoColumnsWidth = 600.dp
private val CardGap = 12.dp

/**
 * The Stats tab's Summary: how the bots in scope are doing, a card per question (profit, return on
 * what was invested, drawdown, trades, ratios, costs), then how each is set up, folded. With several bots the figures are
 * theirs together, with a line per bot under them.
 */
@Composable
internal fun SummaryPage(viewModel: GeneralViewModel) {
    val state by viewModel.state.collectAsState()
    val backtest = LocalBacktest.current

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
        state.botInfos.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    state.error ?: "No enabled bots",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoColumns = maxWidth >= TwoColumnsWidth
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    // Nothing on top: the selector's own touch margins are the gap, as on the other pages.
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current)
            ) {
                // Long / Short only splits anything when a bot in view can short (futures, or
                // `short_allowed`); otherwise everything is long and the figures stay on All.
                val canShort = state.botInfos.any { (_, info) -> info.shortAllowed }
                val direction = if (canShort) state.directionFilter else TradeDirection.ALL
                if (canShort) {
                    DirectionFilterRow(selected = direction, onSelect = { viewModel.setDirectionFilter(it) })
                }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                    state.error?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    SummaryCards(state, direction, twoColumns)
                    if (backtest == null) SetupCard(state, direction) else BacktestSetupCard(backtest)
                }
            }
        }
    }
}

@Composable
private fun SummaryCards(state: GeneralState, direction: TradeDirection, twoColumns: Boolean) {
    val backtest = LocalBacktest.current
    val stakes = state.botInfos.map { (bot, info) -> bot.id to info.stakeCurrency }
    // Each bot with its figures for the direction.
    val bots = state.botInfos.map { (bot, info) -> bot to info.inDirection(direction) }
    val totals = remember(bots) { SummaryTotals(bots.map { it.second }) }
    // The period before's figures, while comparing; null when nothing closed in it.
    val before = remember(state.comparison, direction) {
        state.comparison?.let { c -> SummaryTotals(c.botInfos.map { (_, info) -> info.inDirection(direction) }) }
            ?.takeIf { it.wins + it.losses > 0 }
    }
    val runs = remember(state.closedTrades, stakes, direction) { closedTradeRuns(state.closedTrades, stakes, direction) }
    val fees = feeSummary(state.feeTotals, stakes, direction)
    val durations = averageDurations(state.durationStats, stakes.map { it.first }.toSet(), direction)

    // With a period, its figures are over it: from its start, or the bot's when that's later.
    fun since(botStart: String) = state.periodFrom?.let { maxOf(it, botStart) } ?: botStart
    // What the figures run to: now, the period's end or the backtest's.
    val endMs = state.periodToMs ?: backtest?.toMs
    val profit = @Composable { ProfitCard(bots, totals, since(state.aggregated.botStartDate), endMs = endMs, overPeriod = state.periodFrom != null, runs = runs, before = before) }
    // Only with All: what was invested isn't split by direction.
    val invested = @Composable { if (direction == TradeDirection.ALL) InvestedCard(state.botInfos, state.investedBalances) }
    val rated = remember(bots, state.periodFrom) { bots.map { (bot, info) -> bot to info.copy(botStartDate = since(info.botStartDate)) } }
    val drawdown = @Composable { DrawdownCard(bots, totals, before, endMs) }
    val trades = @Composable { TradesCard(bots, totals, runs.streaks, durations, runs.gross, runs.durations, before) }
    val days = @Composable { DaysCard(runs) }
    val ratios = @Composable { RatiosCard(rated, totals, before, endMs) }
    val costs = @Composable { CostsCard(totals, fees, runs.feeShareOfGross) }
    val report = @Composable { backtest?.let { BacktestReportCard(it) } }

    state.comparison?.let { CompareHeader(it, before, totals) }
    if (twoColumns) {
        Row(horizontalArrangement = Arrangement.spacedBy(CardGap)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                profit()
                invested()
                trades()
                report()
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                drawdown()
                ratios()
                costs()
                days()
            }
        }
    } else {
        profit()
        invested()
        drawdown()
        trades()
        days()
        ratios()
        costs()
        report()
    }
}
