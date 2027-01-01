package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinChartWidth
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidthBesideDetail
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceMinWidth
import com.codeskraps.freqdroid.feature.common.ui.BotWorkspaceDetailWidth
import com.codeskraps.freqdroid.feature.common.ui.PaneSplit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TwoPaneTest {

    @Test
    fun theTabsOpenTheirDetailsBesideThem() {
        assertTrue(isDetailOf(null, MainTab.BOTS, AppRoute.Bot(1)))
        assertTrue(isDetailOf(null, MainTab.BOTS, AppRoute.TradeDetail(1, 2)))
        assertTrue(isDetailOf(null, MainTab.PAIRS, AppRoute.Chart(1, "BTC/USDT")))
        assertFalse(isDetailOf(null, MainTab.PAIRS, AppRoute.Bot(1)))
        assertFalse(isDetailOf(null, MainTab.STATS, AppRoute.Chart(1)))
    }

    @Test
    fun aBotOpensItsTradesChartAndConfigBesideIt() {
        listOf(AppRoute.TradeDetail(1, 2), AppRoute.Chart(1), AppRoute.BotConfig(1)).forEach {
            assertTrue(isDetailOf(AppRoute.Bot(1), MainTab.BOTS, it), it.toString())
        }
        assertFalse(isDetailOf(AppRoute.Bot(1), MainTab.BOTS, AppRoute.Settings))
        // The workspace chart's order button.
        assertTrue(isDetailOf(AppRoute.Bot(1), MainTab.BOTS, AppRoute.Trade(1, "BTC/USDT")))
    }

    @Test
    fun aChartOpensTheOrderFormOnItsRightWhenThereIsRoom() {
        val trade = AppRoute.Trade(1, "BTC/USDT")
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(ChartWithDetailMinWidth, AppRoute.Chart(1, "BTC/USDT"), MainTab.PAIRS, trade, homeIsBot = false))
        // Narrower, the chart isn't squeezed into the list's width: the form covers it.
        assertEquals(Panes.ONE, panesFor(900.dp, AppRoute.Chart(1, "BTC/USDT"), MainTab.PAIRS, trade, homeIsBot = false))
        assertEquals(Panes.ONE, panesFor(1400.dp, AppRoute.Chart(1), MainTab.BOTS, AppRoute.Settings, homeIsBot = false))
    }

    @Test
    fun aTabletInLandscapeKeepsTheWorkspaceBesideATrade() {
        // Pixel Tablet: 1280 dp, less the 80 dp rail. A trade's Chart then shows on the workspace's chart.
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(1200.dp, AppRoute.Bot(1), MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = false))
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(1200.dp, null, MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = true))
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(WorkspaceWithDetailMinWidth - 1.dp, AppRoute.Bot(1), MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = false))
    }

    @Test
    fun theOrderFormStaysBesideTheWorkspace() {
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(WorkspaceWithDetailMinWidth, null, MainTab.BOTS, AppRoute.Trade(1, "BTC/USDT"), homeIsBot = true))
    }

    @Test
    fun aBotBesideTheBotListIsTheWholeWorkspaceWhenThereIsRoom() {
        assertTrue(detailFillsWidth(ListAndWorkspaceMinWidth, null, AppRoute.Bot(1)))
        assertFalse(detailFillsWidth(ListAndWorkspaceMinWidth - 1.dp, null, AppRoute.Bot(1)))
        assertFalse(detailFillsWidth(1600.dp, null, AppRoute.TradeDetail(1, 2)))
        assertFalse(detailFillsWidth(1600.dp, AppRoute.Settings, AppRoute.ManageBots))
    }

    @Test
    fun aChartBesideItsListFillsTheWidth() {
        assertTrue(detailFillsWidth(TwoPaneMinWidth, null, AppRoute.Chart(1, "BTC/USDT")))
        assertTrue(detailFillsWidth(1600.dp, AppRoute.Bot(1), AppRoute.Chart(1, "BTC/USDT")))
    }

    @Test
    fun backOnThePairsChartClosesItsOrderFormAndKeepsTheChart() {
        val stack = stack(AppRoute.Chart(1, "BTC/USDT"), AppRoute.Trade(1, "BTC/USDT"))
        ListPaneNavigator(stack, BackStackNavigator(stack), stack[1], { MainTab.PAIRS }).pop()
        assertEquals(listOf(null, AppRoute.Chart(1, "BTC/USDT")), stack.map { it.route })
    }

    @Test
    fun backOnABotClosesItsTradeAndKeepsTheBot() {
        val stack = stack(AppRoute.Bot(2), AppRoute.TradeDetail(2, 5))
        ListPaneNavigator(stack, BackStackNavigator(stack), stack[1], { MainTab.BOTS }).pop()
        assertEquals(listOf(null, AppRoute.Bot(2)), stack.map { it.route })
    }

    @Test
    fun aTabsOwnDetailIsABotOnBotsOrAChartOnPairs() {
        assertTrue(isTabDetail(MainTab.BOTS, AppRoute.Bot(1), homeIsBot = false))
        assertFalse(isTabDetail(MainTab.BOTS, AppRoute.Bot(1), homeIsBot = true))
        assertFalse(isTabDetail(MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = true))
        assertTrue(isTabDetail(MainTab.PAIRS, AppRoute.Chart(1), homeIsBot = true))
        assertFalse(isTabDetail(MainTab.PAIRS, AppRoute.Bot(1), homeIsBot = false))
        assertFalse(isTabDetail(MainTab.STATS, AppRoute.Chart(1), homeIsBot = false))
        // Only over the tab's root.
        assertFalse(isTabDetail(stack(AppRoute.Settings, AppRoute.Bot(1)), 2, MainTab.BOTS, homeIsBot = false))
    }

    @Test
    fun backOnAnotherTabsChartLeavesItWithItsOrderForm() {
        val stack = stack(AppRoute.Chart(1, "BTC/USDT"), AppRoute.Trade(1, "BTC/USDT"))
        ListPaneNavigator(stack, BackStackNavigator(stack), stack[1], { MainTab.BOTS }).pop()
        assertEquals(listOf(StackEntry.Main), stack.toList())
    }

    @Test
    fun chartsStatsAndAddBotFillTheWidthAlone() {
        assertTrue(fillsWidth(900.dp, AppRoute.Chart(1), MainTab.BOTS, homeIsBot = false))
        assertTrue(fillsWidth(900.dp, null, MainTab.STATS, homeIsBot = false))
        assertTrue(fillsWidth(900.dp, AppRoute.BotSetup(), MainTab.BOTS, homeIsBot = false))
        // The logs: over everything, the whole width, never a pane beside the bot.
        assertTrue(fillsWidth(900.dp, AppRoute.Logs(1), MainTab.BOTS, homeIsBot = false))
        assertFalse(isDetailOf(AppRoute.Bot(1), MainTab.BOTS, AppRoute.Logs(1)))
        assertEquals(Panes.ONE, panesFor(2000.dp, AppRoute.Bot(1), MainTab.BOTS, AppRoute.Logs(1), homeIsBot = false))
        assertEquals(Panes.ONE, panesFor(2000.dp, null, MainTab.BOTS, AppRoute.Logs(1), homeIsBot = true))
        assertFalse(fillsWidth(900.dp, AppRoute.Settings, MainTab.BOTS, homeIsBot = false))
        assertFalse(fillsWidth(900.dp, null, MainTab.PAIRS, homeIsBot = false))
    }

    @Test
    fun settingsOpensItsPagesBesideIt() {
        assertTrue(isDetailOf(AppRoute.Settings, MainTab.BOTS, AppRoute.ManageBots))
        assertTrue(isDetailOf(AppRoute.Settings, MainTab.BOTS, AppRoute.ColourSettings))
        assertFalse(isDetailOf(AppRoute.Settings, MainTab.BOTS, AppRoute.BotSetup()))
    }

    @Test
    fun screensThatArentListsOpenFullWidth() {
        assertFalse(isDetailOf(AppRoute.Chart(1), MainTab.BOTS, AppRoute.TradeDetail(1, 2)))
        assertFalse(isDetailOf(AppRoute.TradeDetail(1, 2), MainTab.BOTS, AppRoute.Chart(1)))
    }

    private fun stack(vararg routes: AppRoute) =
        mutableStateListOf(StackEntry.Main).apply { routes.forEach { add(StackEntry.of(it)) } }

    @Test
    fun anotherDetailFromTheListReplacesTheOneShown() {
        val stack = stack(AppRoute.Bot(1), AppRoute.TradeDetail(1, 2))
        val list = stack[1]
        val navigator = ListPaneNavigator(stack, BackStackNavigator(stack), list, { MainTab.BOTS })
        navigator.push(AppRoute.Chart(1, "ETH/USDT"))
        assertEquals(listOf(null, AppRoute.Bot(1), AppRoute.Chart(1, "ETH/USDT")), stack.map { it.route })
    }

    @Test
    fun somethingElseFromTheListIsPushedOnTop() {
        val stack = stack(AppRoute.Bot(1), AppRoute.TradeDetail(1, 2))
        val navigator = ListPaneNavigator(stack, BackStackNavigator(stack), stack[1], { MainTab.BOTS })
        navigator.push(AppRoute.Settings)
        assertEquals(4, stack.size)
    }

    @Test
    fun backInTheListLeavesTheListAndItsDetail() {
        val stack = stack(AppRoute.Notifications(), AppRoute.TradeDetail(1, 2))
        val navigator = ListPaneNavigator(stack, BackStackNavigator(stack), stack[1], { MainTab.BOTS })
        navigator.pop()
        assertEquals(listOf(StackEntry.Main), stack.toList())
    }

    @Test
    fun theTabsAsTheListReplaceTheDetailToo() {
        val stack = stack(AppRoute.Chart(1, "BTC/USDT"))
        val navigator = ListPaneNavigator(stack, BackStackNavigator(stack), stack[0], { MainTab.PAIRS })
        navigator.push(AppRoute.Chart(1, "ETH/USDT"))
        assertEquals(listOf(null, AppRoute.Chart(1, "ETH/USDT")), stack.map { it.route })
    }

    @Test
    fun aBotsScreenIsABotOrTheOneBotsTab() {
        assertTrue(isBotScreen(AppRoute.Bot(1), MainTab.PAIRS, homeIsBot = false))
        assertTrue(isBotScreen(null, MainTab.BOTS, homeIsBot = true))
        assertFalse(isBotScreen(null, MainTab.BOTS, homeIsBot = false))
        assertFalse(isBotScreen(null, MainTab.PAIRS, homeIsBot = true))
        assertFalse(isBotScreen(AppRoute.Chart(1), MainTab.BOTS, homeIsBot = true))
    }

    @Test
    fun panesNeedTheRoomForTwo() {
        assertEquals(Panes.ONE, panesFor(839.dp, AppRoute.Settings, MainTab.BOTS, AppRoute.ManageBots, homeIsBot = false))
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(840.dp, AppRoute.Settings, MainTab.BOTS, AppRoute.ManageBots, homeIsBot = false))
        assertEquals(Panes.ONE, panesFor(1400.dp, AppRoute.Chart(1), MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = false))
    }

    @Test
    fun theWorkspaceStaysBesideATradeWhenThereIsRoom() {
        val trade = AppRoute.TradeDetail(1, 2)
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(WorkspaceWithDetailMinWidth, AppRoute.Bot(1), MainTab.BOTS, trade, homeIsBot = false))
        assertEquals(Panes.WORKSPACE_AND_DETAIL, panesFor(1376.dp, null, MainTab.BOTS, trade, homeIsBot = true))
        // Narrower, the bot's screen is a list beside it.
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1032.dp, null, MainTab.BOTS, trade, homeIsBot = true))
        // A chart beside the workspace's own would be two.
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1376.dp, AppRoute.Bot(1), MainTab.BOTS, AppRoute.Chart(1), homeIsBot = false))
    }

    @Test
    fun theOpenedDuoBesideItsTabColumnHasTwoPanes() {
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(867.dp, null, MainTab.BOTS, AppRoute.TradeDetail(1, 2), homeIsBot = true))
    }

    @Test
    fun theOneBotsTabDoesntOpenItsBotBesideItself() {
        assertEquals(Panes.ONE, panesFor(1376.dp, null, MainTab.BOTS, AppRoute.Bot(1), homeIsBot = true))
        assertEquals(Panes.LIST_AND_DETAIL, panesFor(1376.dp, null, MainTab.BOTS, AppRoute.Bot(1), homeIsBot = false))
    }

    @Test
    fun paneRulesTakeTheTabByIndex() {
        assertEquals(Panes.LIST_AND_DETAIL, PaneRules.panes(1032f, null, 1, AppRoute.Chart(1, "BTC/USDT"), homeIsBot = false))
        assertTrue(PaneRules.isWorkspace(1032f, null, 0, homeIsBot = true))
        assertFalse(PaneRules.isWorkspace(1032f, null, 1, homeIsBot = true))
    }

    /** What's beside the detail never gets narrower than the layout needs, so a drag can't change the layout. */
    @Test
    fun aDraggedDetailLeavesTheWorkspaceOrTheChartItsNarrowest() {
        for (saved in listOf(null, 1.dp, 5000.dp)) {
            for (extra in 0..1000) {
                val workspace = WorkspaceWithDetailMinWidth + extra.dp
                assertTrue(detailSplit(workspace, AppRoute.Bot(1), saved).ofTheOther(workspace).size >= BotWorkspaceMinWidthBesideDetail)
                val chart = ChartWithDetailMinWidth + extra.dp
                assertTrue(detailSplit(chart, AppRoute.Chart(1, "BTC/USDT"), saved).ofTheOther(chart).size >= BotWorkspaceMinChartWidth)
            }
        }
    }

    @Test
    fun theDetailIs440UntilDraggedThen360To640() {
        assertEquals(440.dp, detailSplit(WorkspaceWithDetailMinWidth, null, saved = null).size)
        val wide = detailSplit(2000.dp, null, saved = null)
        assertEquals(440.dp, wide.size)
        assertEquals(360.dp, wide.range?.start)
        assertEquals(640.dp, wide.range?.endInclusive)
        // The narrowest workspace with a detail can only give the chart more.
        assertEquals(440.dp, detailSplit(WorkspaceWithDetailMinWidth, null, saved = 600.dp).range?.endInclusive)
    }

    @Test
    fun theOtherPanesSplitMirrorsIt() {
        val room = 1501.dp
        val other = detailSplit(room, null, saved = 500.dp).ofTheOther(room)
        assertEquals(1000.dp, other.size)
        assertEquals(860.dp, other.range?.start)
        assertEquals(1140.dp, other.range?.endInclusive)
    }

    /** A bot beside its list is the workspace, or isn't, whatever the list was dragged to. */
    @Test
    fun aDraggedListNeverChangesTheBotsLayout() {
        for (saved in listOf(null, 1.dp, 5000.dp)) {
            for (width in 841..2000) {
                val room = width.dp
                val bot = room - 1.dp - listSplit(room, AppRoute.Bot(1), saved).size
                assertEquals(room >= ListAndWorkspaceMinWidth, bot >= BotWorkspaceMinWidth, "at $width, $saved")
                assertTrue(bot >= BotWorkspaceDetailWidth, "at $width, $saved")
            }
        }
    }

    @Test
    fun theListIs400UntilDraggedThen320To480() {
        val chart = AppRoute.Chart(1, "BTC/USDT")
        assertEquals(PaneSplit(400.dp, null), listSplit(TwoPaneMinWidth, chart, saved = 330.dp))
        val wide = listSplit(1400.dp, chart, saved = null)
        assertEquals(400.dp, wide.size)
        assertEquals(320.dp, wide.range?.start)
        assertEquals(480.dp, wide.range?.endInclusive)
        for (width in 841..2000) {
            for (detail in listOf(chart, AppRoute.Bot(1))) {
                val split = listSplit(width.dp, detail, saved = null)
                assertEquals(400.dp, split.size, "at $width")
                assertTrue(split.range != null, "at $width")
            }
        }
    }
}
