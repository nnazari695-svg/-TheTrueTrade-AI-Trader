package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.BacktestRef
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.screens.tradedetail.TradeDetailContent
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartContent
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceRowContent
import com.codeskraps.freqdroid.feature.dashboard.stats.StatsContent
import org.koin.compose.KoinIsolatedContext

/**
 * The backtest the Stats pages are showing; null when they show bots. A backtest is over, so "now"
 * is its end ([BacktestResult.toMs]), and it has no state, no open trades and no current prices.
 */
internal val LocalBacktest = staticCompositionLocalOf<BacktestResult?> { null }

/** The period up to the backtest's end: "the last 3 months" are its last three, and nothing runs to now. */
internal fun StatsPeriod.endingAt(endMs: Long): StatsPeriod = when (this) {
    StatsPeriod.All -> this
    is StatsPeriod.Last -> copy(endMs = endMs)
    is StatsPeriod.Between -> if (toMs == null) copy(toMs = endMs) else this
}

/** A saved backtest on the Stats pages. */
@Composable
fun BacktestResultContent(route: AppRoute.BacktestResult) {
    OpenBacktest(BacktestKey(route.serverId, route.file, route.strategy)) { StatsContent() }
}

/** A pair's, a tag's or an exit reason's trades in a backtest. */
@Composable
fun BacktestRowContent(route: AppRoute.BacktestRow) {
    OpenBacktest(BacktestKey(route.serverId, route.file, route.strategy)) {
        PerformanceRowContent(AppRoute.PerformanceRow(route.tab, route.label, BACKTEST_BOT_ID, route.period, route.currency))
    }
}

/** One of a backtest's trades. */
@Composable
fun BacktestTradeContent(route: AppRoute.BacktestTrade) {
    OpenBacktest(BacktestKey(route.serverId, route.file, route.strategy), route.tradeId) {
        TradeDetailContent(BACKTEST_BOT_ID, route.tradeId)
    }
}

/** A pair's candles in a backtest, with its trades: on one of them, or on the last. */
@Composable
fun BacktestChartContent(route: AppRoute.BacktestChart) {
    OpenBacktest(BacktestKey(route.serverId, route.file, route.strategy)) {
        ChartContent(route.pair, BACKTEST_BOT_ID, route.tradeId)
    }
}

/** [content] in [key]'s [BacktestSession], once it's open. [tradeId]: the trade it's about, which its chart opens on. */
@Composable
private fun OpenBacktest(key: BacktestKey, tradeId: Int? = null, content: @Composable () -> Unit) {
    val model = rememberViewModel<BacktestResultViewModel>()
    LaunchedEffect(key) { model.open(key) }
    val state by model.state.collectAsState()
    when (val now = state) {
        is BacktestResultState.Open -> {
            val navigator = LocalAppNavigator.current
            val within = remember(navigator, key, tradeId) { BacktestNavigator(navigator, key, tradeId) }
            KoinIsolatedContext(now.session.koin) {
                CompositionLocalProvider(
                    LocalBacktest provides now.session.result,
                    LocalAppNavigator provides within,
                    content = content
                )
            }
        }
        BacktestResultState.Loading -> {
            ProvideChrome(ScreenChrome(title = key.strategy))
            Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                FreqDroidSpinner()
                Text(
                    "Getting the backtest. A long one can take a while.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        is BacktestResultState.Failed -> {
            ProvideChrome(ScreenChrome(title = key.strategy))
            Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Couldn't open this backtest", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(
                    now.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
                TextButton(onClick = model::retry, modifier = Modifier.padding(top = 8.dp)) { Text("Retry") }
            }
        }
    }
}

/** What the pages open from a backtest stays in it: its trades and rows, not the bots'. */
private class BacktestNavigator(
    private val navigator: AppNavigator,
    private val key: BacktestKey,
    private val tradeId: Int?
) : AppNavigator by navigator {
    override fun push(route: AppRoute) = navigator.push(
        when (route) {
            is AppRoute.PerformanceRow -> AppRoute.BacktestRow(
                key.serverId, key.filename, key.strategy, route.tab, route.label, route.period, route.currency
            )
            is AppRoute.TradeDetail -> AppRoute.BacktestTrade(key.serverId, key.filename, key.strategy, route.tradeId)
            is AppRoute.Chart -> AppRoute.BacktestChart(key.serverId, key.filename, key.strategy, route.pair, tradeId)
            // The result's Compare doesn't know which run it is.
            is AppRoute.BacktestCompare -> AppRoute.BacktestCompare(listOf(BacktestRef(key.serverId, key.filename, key.strategy)))
            else -> route
        }
    )
}
