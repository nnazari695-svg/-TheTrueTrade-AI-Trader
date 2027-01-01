package com.codeskraps.freqdroid.feature.bot.main

import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.dashboard.stats.StatsPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Usage-stats page names are stable paths without ids, pairs or names (CLAUDE.md). */
class RoutePagesTest {

    @Test
    fun routesCountAsStablePagesWithoutTheirArguments() {
        assertEquals("home", AppRoute.Bots.page)
        assertEquals("pairs", AppRoute.Pairs.page)
        assertEquals("backtest", AppRoute.Backtest.page)
        assertEquals("chart", AppRoute.Chart(botId = 7, pair = "BTC/USDT").page)
        assertEquals("logs", AppRoute.Logs(botId = 7).page)
        assertEquals("bot/overview", AppRoute.Bot(botId = 7).page)
        assertEquals("trade-detail", AppRoute.TradeDetail(botId = 3, tradeId = 41).page)
        assertEquals("notifications", AppRoute.Notifications(botName = "My bot").page)
        assertEquals("bot-setup", AppRoute.BotSetup().page)
        assertEquals("bot-setup", AppRoute.BotSetup(botId = 3).page)
        assertEquals("settings", AppRoute.Settings.page)
        assertEquals("settings/bots", AppRoute.ManageBots.page)
        assertEquals("settings/notifications", AppRoute.NtfySettings.page)
        assertEquals("settings/bot-channels", AppRoute.BotChannels.page)
        assertEquals("settings/colour", AppRoute.ColourSettings.page)
    }

    @Test
    fun statsCountsItsChipsInstead() {
        assertNull(AppRoute.Stats.page)
        assertEquals(
            listOf(
                "stats/summary", "stats/profit", "stats/calendar", "stats/cumulative", "stats/equity", "stats/balance",
                "stats/distribution", "stats/best-worst", "stats/timing", "stats/market", "stats/what-if",
                "stats/trades-log", "stats/performance", "stats/long-short",
                "stats/adds-trims"
            ),
            StatsPage.entries.map { it.page }
        )
    }

    @Test
    fun theBottomBarShowsTheTabRoots() {
        assertEquals(listOf(AppRoute.Bots, AppRoute.Pairs, AppRoute.Stats, AppRoute.Backtest), MainTab.entries.map { it.route })
        assertTrue(MainTab.entries.all { it.route.isTabRoot })
        assertFalse(AppRoute.Bot(botId = 1).isTabRoot)
        assertFalse(AppRoute.Settings.isTabRoot)
    }
}
