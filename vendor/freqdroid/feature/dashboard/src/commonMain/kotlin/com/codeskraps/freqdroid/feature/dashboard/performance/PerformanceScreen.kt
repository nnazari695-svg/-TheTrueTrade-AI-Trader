package com.codeskraps.freqdroid.feature.dashboard.performance

import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.domain.model.RowFigures
import com.codeskraps.freqdroid.feature.common.ui.StatsFigures
import com.codeskraps.freqdroid.feature.common.ui.figuresTableWidth
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmt4
import com.codeskraps.freqdroid.feature.common.util.formatDuration
import com.codeskraps.freqdroid.feature.common.ui.statsTableItems
import com.codeskraps.freqdroid.feature.dashboard.insights.CurrencyRow
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator

@Composable
internal fun PerformancePage(viewModel: PerformanceViewModel, readableWidth: Dp) {
    val state by viewModel.state.collectAsState()
    val navigator = LocalAppNavigator.current

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    val sideways = rememberScrollState()

    // The tab chips scroll away with the list; the table's column header sticks instead.
    // Only a table with more figures takes more than the readable width: the chips over it stay put.
    LazyColumn(
        modifier = Modifier.fillMaxSize().wrapContentWidth()
            .widthIn(max = if (state.showFigures) maxOf(readableWidth, figuresTableWidth(FIGURES.size)) else readableWidth).fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {
        item {
            Column(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = readableWidth)) {
                TabRow(
                    activeTab = state.activeTab,
                    onTabSelected = { viewModel.setTab(it) }
                )
                CurrencyRow(state.currencies, state.currency, viewModel::setCurrency, Modifier.padding(horizontal = 8.dp))
                if (state.hasFigures) FiguresRow(state.showFigures, viewModel::setShowFigures)
            }
        }
        when {
            state.isLoading -> item {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    FreqDroidSpinner()
                }
            }
            state.error != null -> item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
            }
            else -> {
                val (rows, labelHeader) = state.activeRows
                statsTableItems(
                    rows = rows,
                    labelHeader = labelHeader,
                    labelsArePairs = state.activeTab == PerformanceTab.PERFORMANCE,
                    currency = state.currency,
                    figures = if (!state.showFigures) null else StatsFigures(FIGURES.map { it.first }, sideways) { label ->
                        val of = state.figures[label].takeIf { state.figuresTab == state.activeTab }
                        FIGURES.map { (_, text) -> of?.let(text).orEmpty() }
                    },
                    onRowClick = { label ->
                        navigator.push(
                            AppRoute.PerformanceRow(
                                tab = state.activeTab,
                                label = label,
                                botId = state.botId,
                                period = state.period.routeArg(),
                                // A tag's trades can be in several currencies; the table shows one.
                                currency = if (state.currencies.size > 1) state.currency else ""
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun FiguresRow(shown: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        SelectorChip(text = "More figures", selected = shown, onClick = { onChange(!shown) })
        if (shown) Text(
            "Of each row's trades alone, over the starting balance",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A backtest row's figures, as its columns: what they're called and how they're written. "–" where there's nothing to divide by. */
internal val FIGURES: List<Pair<String, (RowFigures) -> String>> = listOf(
    "Win rate" to { f -> "${fmt2(f.winRate * 100)}%" },
    "Avg held" to { f -> if (f.avgHeldMs < 60_000L) "<1m" else formatDuration(f.avgHeldMs) },
    "Profit factor" to { f -> f.profitFactor.orDash() },
    "Expectancy ratio" to { f -> f.expectancyRatio.orDash() },
    "Sharpe" to { f -> f.sharpe.orDash() },
    "Sortino" to { f -> f.sortino.orDash() },
    "Calmar" to { f -> f.calmar.orDash() },
    "CAGR" to { f -> "${fmt2(f.cagr * 100)}%" },
    "SQN" to { f -> f.sqn.orDash() },
    "P-value" to { f -> if (f.pValue < 0.0001) "<0.0001" else fmt4(f.pValue) },
    "Max drawdown" to { f -> "${fmt2(f.maxDrawdown * 100)}%" }
)

private fun Double?.orDash(): String = this?.let(::fmt2) ?: "–"

/** The rows of the tab shown, and what their labels are. */
internal val PerformanceScreenState.activeRows: Pair<List<StatsRow>, String>
    get() = when (activeTab) {
        PerformanceTab.PERFORMANCE -> stats.performance to "Pair"
        PerformanceTab.ENTRIES     -> stats.entries to "Enter Tag"
        PerformanceTab.EXITS       -> stats.exits to "Exit Reason"
        PerformanceTab.MIX_TAG     -> stats.mixTags to "Mix Tag"
    }

internal val PerformanceTab.label: String
    get() = when (this) {
        PerformanceTab.PERFORMANCE -> "Pairs"
        PerformanceTab.ENTRIES     -> "Entries"
        PerformanceTab.EXITS       -> "Exits"
        PerformanceTab.MIX_TAG     -> "Mix Tag"
    }

@Composable
private fun TabRow(activeTab: PerformanceTab, onTabSelected: (PerformanceTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PerformanceTab.entries.forEach { tab ->
            SelectorChip(
                text = tab.label,
                selected = activeTab == tab,
                onClick = { onTabSelected(tab) },
                modifier = Modifier.weight(1f),
                fillWidth = true
            )
        }
    }
}
