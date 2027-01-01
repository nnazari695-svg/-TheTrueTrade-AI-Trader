package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.feature.backtest.BacktestContent
import com.codeskraps.freqdroid.feature.backtest.BacktestCandlesContent
import com.codeskraps.freqdroid.feature.backtest.BacktestNewContent
import com.codeskraps.freqdroid.feature.bot.bots.ManageBotsContent
import com.codeskraps.freqdroid.feature.bot.botsetup.BotSetupContent
import com.codeskraps.freqdroid.feature.bot.settings.BotChannelsContent
import com.codeskraps.freqdroid.feature.bot.settings.ColourSettingsContent
import com.codeskraps.freqdroid.feature.bot.settings.NtfySettingsContent
import com.codeskraps.freqdroid.feature.bot.settings.SettingsContent
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.screens.botconfig.BotConfigContent
import com.codeskraps.freqdroid.feature.common.screens.trade.TradeContent
import com.codeskraps.freqdroid.feature.common.screens.tradedetail.TradeDetailContent
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestChartContent
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestCompareContent
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestResultContent
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestRowContent
import com.codeskraps.freqdroid.feature.dashboard.backtest.BacktestTradeContent
import com.codeskraps.freqdroid.feature.dashboard.botcomparison.BotComparisonContent
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartContent
import com.codeskraps.freqdroid.feature.dashboard.chart.ChartPanel
import androidx.compose.ui.Modifier
import com.codeskraps.freqdroid.feature.dashboard.logs.LogsContent
import com.codeskraps.freqdroid.feature.dashboard.notifications.NotificationsContent
import com.codeskraps.freqdroid.feature.dashboard.pairs.PairsContent
import com.codeskraps.freqdroid.feature.dashboard.performance.PerformanceRowContent
import com.codeskraps.freqdroid.feature.dashboard.stats.StatsContent
import com.codeskraps.freqdroid.feature.trade.overview.BotOverviewContent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

/**
 * The content of every route, for both shells. Exhaustive on purpose: a new [AppRoute] doesn't
 * compile until it has content here (and a `page` in AppRoute).
 */
@Composable
fun RouteContent(route: AppRoute) {
    when (route) {
        AppRoute.Bots -> WithTradingBots("Bots") { BotsTabContent() }
        AppRoute.Pairs -> WithTradingBots("Pairs") { PairsContent() }
        AppRoute.Stats -> WithTradingBots("Stats") { StatsContent() }
        AppRoute.Backtest -> BacktestContent()
        is AppRoute.Bot -> BotOverviewContent(route.botId, chartPanel = workspaceChart(route.botId))
        is AppRoute.Chart -> ChartContent(initialPair = route.pair, botId = route.botId)
        is AppRoute.Trade -> TradeContent(route.botId, route.pair, route.tradeId, route.mode)
        is AppRoute.TradeDetail -> TradeDetailContent(route.botId, route.tradeId)
        is AppRoute.Logs -> LogsContent(route.botId)
        is AppRoute.BotConfig -> BotConfigContent(route.botId)
        is AppRoute.BotSetup -> BotSetupContent(route.botId)
        is AppRoute.Notifications -> NotificationsContent(route.botName)
        is AppRoute.PerformanceRow -> PerformanceRowContent(route)
        is AppRoute.BacktestResult -> BacktestResultContent(route)
        is AppRoute.BacktestRow -> BacktestRowContent(route)
        is AppRoute.BacktestTrade -> BacktestTradeContent(route)
        is AppRoute.BacktestChart -> BacktestChartContent(route)
        is AppRoute.BacktestCompare -> BacktestCompareContent(route)
        is AppRoute.BacktestNew -> BacktestNewContent(route)
        is AppRoute.BacktestCandles -> BacktestCandlesContent(route)
        AppRoute.Settings -> SettingsContent()
        AppRoute.ManageBots -> ManageBotsContent()
        AppRoute.NtfySettings -> NtfySettingsContent()
        AppRoute.BotChannels -> BotChannelsContent()
        AppRoute.ColourSettings -> ColourSettingsContent()
    }
}

/** A trading tab's [content], or, with only backtest servers saved, what's missing. */
@Composable
private fun WithTradingBots(title: String, content: @Composable () -> Unit) {
    val botDataSource: BotLocalDataSource = koinInject()
    val hasTradingBots by remember { botDataSource.observeBots().map { it.isNotEmpty() }.distinctUntilChanged() }
        .collectAsState(initial = true)
    if (hasTradingBots) content() else NoTradingBots(title)
}

/**
 * The Bots tab: the totals and a card per bot, or, with exactly one enabled bot, that bot's
 * screen (its model tagged by bot, see [BotOverviewContent]).
 */
@Composable
private fun BotsTabContent() {
    val botDataSource: BotLocalDataSource = koinInject()
    val enabledBots by remember { botDataSource.observeBots().map { bots -> bots.filter { it.isEnabled } } }
        .collectAsState(initial = null)
    val bots = enabledBots ?: return
    val single = bots.singleOrNull()
    if (single != null) {
        BotOverviewContent(single.id, isHome = true, chartPanel = workspaceChart(single.id))
    } else {
        BotComparisonContent()
    }
}

/** The bot workspace's chart (BotOverviewContent on a wide screen): `:feature:dashboard`'s, for [botId]. */
private fun workspaceChart(botId: Long): @Composable (String, Modifier) -> Unit =
    { pair, modifier -> ChartPanel(botId, pair, modifier) }
