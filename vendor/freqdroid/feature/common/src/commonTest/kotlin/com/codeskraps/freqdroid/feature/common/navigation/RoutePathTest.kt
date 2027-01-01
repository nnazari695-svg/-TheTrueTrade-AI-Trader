package com.codeskraps.freqdroid.feature.common.navigation

import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoutePathTest {

    /** One of every route, with the awkward values: a pair with / and :, a bot name with spaces. */
    private val routes = listOf(
        AppRoute.Bots, AppRoute.Pairs, AppRoute.Stats,
        AppRoute.Bot(3),
        AppRoute.Chart(3, "BTC/USDT:USDT"),
        AppRoute.Chart(3),
        AppRoute.Trade(),
        AppRoute.Trade(botId = 2, pair = "ETH/USDT", tradeId = 41, mode = TradeMode.EXIT),
        AppRoute.TradeDetail(3, 412),
        AppRoute.Logs(3),
        AppRoute.BotConfig(3),
        AppRoute.BotSetup(),
        AppRoute.BotSetup(7),
        AppRoute.Notifications(),
        AppRoute.Notifications("My bot & co/ñ"),
        AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "BTC/USDT:USDT"),
        AppRoute.PerformanceRow(PerformanceTab.MIX_TAG, "ema cross roi", botId = 3, period = "between:1700000000000:now", currency = "USDT"),
        AppRoute.BacktestResult(4, "backtest-result-2026-12-01_10-00-00.zip", "My Strategy"),
        AppRoute.BacktestRow(4, "a.zip", "S", PerformanceTab.EXITS, "stop & go", period = "between:1:2", currency = "USDT"),
        AppRoute.BacktestTrade(4, "a.zip", "S", 12),
        AppRoute.BacktestChart(4, "a.zip", "S", "BTC/USDT:USDT", 12),
        AppRoute.BacktestChart(4, "a.zip", "S", "BTC/USDT"),
        AppRoute.BacktestCandles(4),
        AppRoute.BacktestNew(4), AppRoute.BacktestNew(4, botId = 3), AppRoute.BacktestNew(4, botId = 3, fromMs = 1_700_000_000_000),
        AppRoute.BacktestCompare(listOf(BacktestRef(4, "a.zip", "S")), botId = 3),
        AppRoute.BacktestCompare(listOf(BacktestRef(4, "a.zip", "My, Strategy:v2"), BacktestRef(5, "b & c%.zip", "S"))),
        AppRoute.Settings, AppRoute.ManageBots, AppRoute.NtfySettings, AppRoute.BotChannels, AppRoute.ColourSettings,
    )

    @Test
    fun everyRouteReadsBackFromItsPath() {
        routes.forEach { assertEquals(it, routeFromPath(it.path), it.path) }
    }

    @Test
    fun everyKindOfRouteIsCovered() {
        // A new route gets a path in RoutePath.kt (the when there doesn't compile without one); this
        // makes sure it reads back too.
        assertEquals(24, routes.map { it::class }.toSet().size, "a route kind is missing from this list")
    }

    @Test
    fun pathsLookLikeAddresses() {
        assertEquals("/", AppRoute.Bots.path)
        assertEquals("/bot/3/chart?pair=BTC%2FUSDT%3AUSDT", AppRoute.Chart(3, "BTC/USDT:USDT").path)
        assertEquals("/trade?bot=2&trade=41&mode=exit", AppRoute.Trade(botId = 2, tradeId = 41, mode = TradeMode.EXIT).path)
        assertEquals("/bot/3/trade/412", AppRoute.TradeDetail(3, 412).path)
        assertEquals(
            "/stats/performance?tab=entries&label=ema%20cross&bot=3&period=last%3ATHREE_MONTHS",
            AppRoute.PerformanceRow(PerformanceTab.ENTRIES, "ema cross", botId = 3, period = "last:THREE_MONTHS").path
        )
    }

    @Test
    fun aPerformanceRowsPageHasNoLabel() {
        assertEquals("stats/performance/pair", AppRoute.PerformanceRow(PerformanceTab.PERFORMANCE, "BTC/USDT", botId = 3).page)
        assertEquals("stats/performance/mix-tag", AppRoute.PerformanceRow(PerformanceTab.MIX_TAG, "a b").page)
        assertNull(routeFromPath("/stats/performance?tab=pair"))
    }

    @Test
    fun anUnknownOrBrokenPathIsNoRoute() {
        assertNull(routeFromPath("/nope"))
        assertNull(routeFromPath("/bot/abc"))
        assertNull(routeFromPath("/backtest/4/result?file=a.zip"))
        assertNull(routeFromPath("/backtest/x/result?file=a.zip&strategy=S"))
        assertNull(routeFromPath("/backtest/4/nope?file=a.zip&strategy=S"))
        assertNull(routeFromPath("/backtest/compare"))
        assertNull(routeFromPath("/backtest/compare?runs=x:a.zip:S,4:a.zip"))
        assertNull(routeFromPath("/bot/3/trade/x"))
        assertNull(routeFromPath("/bot/3/chart/extra/bits"))
    }

    @Test
    fun anAddressComparesAtMostFourAndEachOnce() {
        val runs = (1L..6L).map { BacktestRef(it, "a.zip", "S") }
        assertEquals(AppRoute.BacktestCompare(runs.take(4)), routeFromPath(AppRoute.BacktestCompare(runs).path))
        assertEquals(AppRoute.BacktestCompare(runs.take(1)), routeFromPath(AppRoute.BacktestCompare(listOf(runs[0], runs[0])).path))
    }

    @Test
    fun anEmptyPathOrJustASlashIsTheBotsTab() {
        assertEquals(AppRoute.Bots, routeFromPath(""))
        assertEquals(AppRoute.Bots, routeFromPath("/"))
    }

    @Test
    fun aHandTypedPairWithAPlainSlashOrPlusStillReads() {
        assertEquals(AppRoute.Chart(1, "BTC/USDT"), routeFromPath("/bot/1/chart?pair=BTC/USDT"))
        assertEquals(AppRoute.Notifications("a b"), routeFromPath("/notifications?bot=a+b"))
        assertEquals(AppRoute.Notifications("50%"), routeFromPath("/notifications?bot=50%"))
    }

    @Test
    fun aBotsScreensNameItInTheTitle() {
        assertEquals("Alpha · FreqDroid", AppRoute.Bot(1).titleWith("Alpha"))
        assertEquals("Bot · FreqDroid", AppRoute.Bot(1).titleWith(null))
        assertEquals("BTC/USDT · Alpha · FreqDroid", AppRoute.Chart(1, "BTC/USDT").titleWith("Alpha"))
        assertEquals("Trade · Alpha · FreqDroid", AppRoute.TradeDetail(1, 3).titleWith("Alpha"))
        assertEquals("Logs · FreqDroid", AppRoute.Logs(1).titleWith(" "))
        // A screen of no one bot never has one.
        assertEquals("Pairs · FreqDroid", AppRoute.Pairs.titleWith("Alpha"))
        assertEquals("Add bot · FreqDroid", AppRoute.BotSetup().titleWith("Alpha"))
        assertEquals("FreqDroid", AppRoute.Bots.title)
    }
}
