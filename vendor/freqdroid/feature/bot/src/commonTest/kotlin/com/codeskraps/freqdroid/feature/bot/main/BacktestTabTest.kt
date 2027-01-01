package com.codeskraps.freqdroid.feature.bot.main

import kotlin.test.assertNull
import com.codeskraps.freqdroid.feature.common.navigation.PerformanceTab
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.BacktestRef
import com.codeskraps.freqdroid.feature.common.navigation.path
import com.codeskraps.freqdroid.feature.common.navigation.routeFromPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Backtest tab comes and goes with a backtest server. */
class BacktestTabTest {

    private fun bot(kind: BotKind) = Bot(name = "b", apiUrl = "http://b", username = "u", password = "p", kind = kind)

    @Test
    fun theTabIsThereOnlyWithAServer() {
        assertEquals(listOf(MainTab.BOTS, MainTab.PAIRS, MainTab.STATS), mainTabs(hasBacktestServer = false))
        assertEquals(MainTab.BACKTEST, mainTabs(hasBacktestServer = true).last())
    }

    @Test
    fun theAppOpensOnBacktestWhenThatIsAllThereIs() {
        val only = SavedKinds.of(listOf(bot(BotKind.BACKTEST)))
        assertTrue(only.any)
        assertEquals(MainTab.BACKTEST, only.startTab(null))
        // The web's plain address is the Bots tab's; another tab asked for is kept.
        assertEquals(MainTab.BACKTEST, only.startTab(MainTab.BOTS))
        assertEquals(MainTab.STATS, only.startTab(MainTab.STATS))
    }

    @Test
    fun withATradingBotTheAppOpensOnBots() {
        val both = SavedKinds.of(listOf(bot(BotKind.TRADING), bot(BotKind.BACKTEST)))
        assertEquals(MainTab.BOTS, both.startTab(null))
        assertEquals(MainTab.BACKTEST, both.startTab(MainTab.BACKTEST))
        val trading = SavedKinds.of(listOf(bot(BotKind.TRADING)))
        // An address for a tab that isn't there.
        assertEquals(MainTab.BOTS, trading.startTab(MainTab.BACKTEST))
        assertFalse(SavedKinds.of(emptyList()).any)
    }

    @Test
    fun aHistoryEntryForATabThatWentShowsBots() {
        val trading = SavedKinds.of(listOf(bot(BotKind.TRADING)))
        assertEquals(MainTab.BOTS, trading.shownTab(MainTab.BACKTEST))
        assertEquals(MainTab.STATS, trading.shownTab(MainTab.STATS))
        assertEquals(MainTab.BACKTEST, SavedKinds.of(listOf(bot(BotKind.BACKTEST))).shownTab(MainTab.BACKTEST))
    }

    @Test
    fun itsAddressComesBack() {
        assertEquals("/backtest", AppRoute.Backtest.path)
        assertEquals(AppRoute.Backtest, routeFromPath("/backtest"))
        assertEquals(MainTab.BACKTEST, NavSnapshot.of("/backtest").tab)
    }

    @Test
    fun fourTabsFitANarrowPhoneAndThreeKeepTheirWidth() {
        assertEquals(FloatingTabWidth, floatingTabWidth(360.dp, count = 3))
        val four = floatingTabWidth(320.dp, count = 4)
        assertTrue(four * 4 + 6.dp + 8.dp <= 320.dp, "$four")
        assertTrue(four >= 64.dp, "$four")
        assertEquals(FloatingTabWidth, floatingTabWidth(600.dp, count = 4))
    }

    private val result = AppRoute.BacktestResult(4, "a.zip", "S")

    @Test
    fun aResultOpensBesideTheListAndFillsTheWidth() {
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1200.dp, null, MainTab.BACKTEST, result, homeIsBot = false))
        assertEquals(Panes.ONE, panesFor(500.dp, null, MainTab.BACKTEST, result, homeIsBot = false))
        // Its trades and rows take the screen, as the Stats tab's do.
        assertEquals(Panes.ONE, panesFor(1200.dp, result, MainTab.BACKTEST, AppRoute.BacktestTrade(4, "a.zip", "S", 1), homeIsBot = false))
        assertTrue(detailFillsWidth(1200.dp, null, result))
        assertTrue(fillsWidth(1200.dp, result, MainTab.BACKTEST, homeIsBot = false))
    }

    private val compare = AppRoute.BacktestCompare(listOf(BacktestRef(4, "a.zip", "S"), BacktestRef(4, "b.zip", "S")))

    @Test
    fun aComparisonOpensBesideTheListAndFillsTheWidth() {
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1200.dp, null, MainTab.BACKTEST, compare, homeIsBot = false))
        assertTrue(detailFillsWidth(1200.dp, null, compare))
        assertTrue(fillsWidth(1200.dp, compare, MainTab.BACKTEST, homeIsBot = false))
        val snapshot = NavSnapshot.of(compare.path)
        assertEquals(MainTab.BACKTEST, snapshot.tab)
        assertEquals(compare, snapshot.route)
        assertEquals("backtest/compare", compare.page)
    }

    @Test
    fun theRunFormOpensBesideTheListAndHasAnAddress() {
        val form = AppRoute.BacktestNew(4)
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1200.dp, null, MainTab.BACKTEST, form, homeIsBot = false))
        assertFalse(detailFillsWidth(1200.dp, null, form))
        val snapshot = NavSnapshot.of(form.path)
        assertEquals("/backtest/4/new", form.path)
        assertEquals(MainTab.BACKTEST, snapshot.tab)
        assertEquals(form, snapshot.route)
        assertEquals("backtest/new", form.page)
    }

    @Test
    fun theCandlesOpenBesideTheList() {
        val candles = AppRoute.BacktestCandles(4)
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1200.dp, null, MainTab.BACKTEST, candles, homeIsBot = false))
        assertEquals(MainTab.BACKTEST, NavSnapshot.of(candles.path).tab)
        assertEquals("backtest/candles", candles.page)
    }

    @Test
    fun aResultsAddressIsOnTheBacktestTab() {
        val snapshot = NavSnapshot.of(result.path)
        assertEquals(MainTab.BACKTEST, snapshot.tab)
        assertEquals(result, snapshot.route)
        assertTrue(snapshot.tabOverBots)
        assertEquals(3, snapshot.chain.size)
    }

    @Test
    fun aBacktestsUsagePagesNameNothing() {
        assertNull(result.page)
        assertEquals("backtest/trade", AppRoute.BacktestTrade(4, "a.zip", "S", 1).page)
        assertEquals("backtest/chart", AppRoute.BacktestChart(4, "a.zip", "S", "BTC/USDT", 1).page)
        assertTrue(fillsWidth(1200.dp, AppRoute.BacktestChart(4, "a.zip", "S", "BTC/USDT"), MainTab.BACKTEST, homeIsBot = false))
        assertEquals(
            "backtest/performance/exit",
            AppRoute.BacktestRow(4, "a.zip", "S", PerformanceTab.EXITS, "roi").page
        )
    }
}
