package com.codeskraps.freqdroid.feature.bot.main

import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistorySyncTest {

    /** A browser's history: entries, the current one, and `go` firing a popstate later. */
    private class FakeHistory(startPath: String = "/") : BrowserHistory {
        val entries = mutableListOf<Pair<String?, String>>(null to startPath)
        var index = 0
        var pendingPops = 0

        override val state get() = entries[index].first
        override val path get() = entries[index].second

        override fun push(state: String, path: String) {
            while (entries.lastIndex > index) entries.removeAt(entries.lastIndex)
            entries.add(state to path)
            index++
        }

        override fun replace(state: String, path: String) {
            entries[index] = state to path
        }

        override fun go(delta: Int) {
            index += delta
            pendingPops++
        }

        /** The browser's back or forward button. */
        fun browse(delta: Int) {
            index += delta
        }

        /** Someone types an address: a new entry without a state. */
        fun type(path: String) {
            while (entries.lastIndex > index) entries.removeAt(entries.lastIndex)
            entries.add(null to path)
            index++
        }

        val paths get() = entries.map { it.second }
    }

    private fun main(tab: MainTab = MainTab.BOTS, vararg routes: AppRoute) =
        NavSnapshot(listOf(StackEntry.Main) + routes.map { StackEntry.of(it) }, tab)

    private fun NavSnapshot.push(route: AppRoute) = copy(entries = entries + StackEntry.of(route))
    private fun NavSnapshot.pop() = copy(entries = entries.dropLast(1))
    private val NavSnapshot.routes get() = entries.map { it.route }

    @Test
    fun aFreshStartOnTheRootIsTheBotsTab() {
        val history = FakeHistory("/")
        val start = HistorySync(history).start()
        assertEquals(listOf<AppRoute?>(null), start.routes)
        assertEquals(MainTab.BOTS, start.tab)
        assertEquals(listOf("/"), history.paths)
    }

    @Test
    fun aTabAddressStartsOnThatTab() {
        assertEquals(MainTab.PAIRS, HistorySync(FakeHistory("/pairs")).start().tab)
    }

    @Test
    fun aSharedLinkOpensItsScreenWithTheBotsTabUnderIt() {
        val history = FakeHistory("/bot/3/chart?pair=BTC%2FUSDT")
        val start = HistorySync(history).start()
        assertEquals(listOf(null, AppRoute.Chart(3, "BTC/USDT")), start.routes)
        assertEquals(listOf("/", "/bot/3/chart?pair=BTC%2FUSDT"), history.paths)
        assertEquals(1, history.index)
    }

    @Test
    fun anUnknownAddressIsTheBotsTab() {
        val start = HistorySync(FakeHistory("/what")).start()
        assertEquals(listOf<AppRoute?>(null), start.routes)
    }

    @Test
    fun pushesAreEntriesAndAPopGoesBack() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val bot = root.push(AppRoute.Bot(3))
        val chart = bot.push(AppRoute.Chart(3, "ETH/USDT"))
        sync.onAppChanged(bot)
        sync.onAppChanged(chart)
        assertEquals(listOf("/", "/bot/3", "/bot/3/chart?pair=ETH%2FUSDT"), history.paths)

        // The app's back arrow: the history goes back, and its popstate changes nothing.
        sync.onAppChanged(bot)
        assertEquals(1, history.index)
        assertEquals(1, history.pendingPops)
        assertNull(sync.onPop())

        // Forward brings the chart back, the same entry.
        history.browse(+1)
        assertEquals(chart, sync.onPop())
    }

    @Test
    fun theBrowsersBackShowsTheEntryBefore() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val bot = root.push(AppRoute.Bot(3))
        sync.onAppChanged(bot)

        history.browse(-1)
        assertEquals(root, sync.onPop())
        // The app shows it: nothing more for the history.
        sync.onAppChanged(root)
        assertEquals(0, history.pendingPops)
        assertEquals(2, history.entries.size)
    }

    @Test
    fun popToRootGoesBackOverEveryScreen() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val bot = root.push(AppRoute.Bot(1))
        sync.onAppChanged(bot)
        sync.onAppChanged(bot.push(AppRoute.Logs(1)))
        sync.onAppChanged(root)
        assertEquals(0, history.index)
        assertEquals(1, history.pendingPops)
    }

    @Test
    fun aScreenOpenedWhileTheHistoryGoesBackWaitsForIt() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.push(AppRoute.Bot(1)))

        // The rail to Pairs over a pushed screen, and Pairs opening its first pair at once.
        val pairs = root.copy(tab = MainTab.PAIRS)
        sync.onAppChanged(pairs)
        sync.onAppChanged(pairs.push(AppRoute.Chart(1, "BTC/USDT")))
        assertNull(sync.onPop())
        assertEquals(listOf("/", "/pairs", "/bot/1/chart?pair=BTC%2FUSDT"), history.paths)
        assertEquals(2, history.index)
        assertEquals(1, history.pendingPops)
    }

    @Test
    fun aTabPickedOverAPushedScreenTakesItsPlace() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.push(AppRoute.Bot(1)))

        // The rail: back to the root and Stats in one change. Stats is over Bots.
        sync.onAppChanged(root.copy(tab = MainTab.STATS))
        assertNull(sync.onPop())
        assertEquals(listOf("/", "/stats"), history.paths)
        assertEquals(MainTab.STATS, HistorySync(history).start().tab)
    }

    @Test
    fun aTabPickedOverScreensGoesBackThenTakesTheTab() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val bot = root.push(AppRoute.Bot(1))
        sync.onAppChanged(bot)
        sync.onAppChanged(bot.push(AppRoute.TradeDetail(1, 4)))

        sync.onAppChanged(root.copy(tab = MainTab.PAIRS))
        assertEquals(0, history.index)
        assertNull(sync.onPop())
        assertEquals(1, history.index)
        assertEquals("/pairs", history.path)
        assertEquals(listOf("/", "/pairs"), history.paths.take(2))
    }

    @Test
    fun aTabIsAnEntryOverBotsAndTheBrowsersBackGoesToBots() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val pairs = root.copy(tab = MainTab.PAIRS)
        sync.onAppChanged(pairs)
        assertEquals(listOf("/", "/pairs"), history.paths)

        history.browse(-1)
        assertEquals(MainTab.BOTS, sync.onPop()?.tab)
        history.browse(+1)
        assertEquals(MainTab.PAIRS, sync.onPop()?.tab)
    }

    @Test
    fun theAppsBackOnATabGoesBackInTheHistory() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.copy(tab = MainTab.STATS))
        // Back on Stats is Bots (MainShell).
        sync.onAppChanged(root)
        assertEquals(0, history.index)
        assertNull(sync.onPop())
        assertEquals(2, history.entries.size)
    }

    @Test
    fun anotherTabReplacesTheTabOverBots() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.copy(tab = MainTab.PAIRS))
        sync.onAppChanged(root.copy(tab = MainTab.STATS))
        assertNull(sync.onPop())
        assertEquals(listOf("/", "/stats"), history.paths)
        // The rail's Bots: back to it.
        sync.onAppChanged(root)
        assertEquals(0, history.index)
    }

    @Test
    fun aScreenOnATabIsAnEntryOverIt() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val pairs = sync.start().copy(tab = MainTab.PAIRS)
        sync.onAppChanged(pairs)
        val chart = pairs.push(AppRoute.Chart(1, "ETH/USDT"))
        sync.onAppChanged(chart)
        assertEquals(listOf("/", "/pairs", "/bot/1/chart?pair=ETH%2FUSDT"), history.paths)

        history.browse(-1)
        assertEquals(MainTab.PAIRS, sync.onPop()?.tab)
        history.browse(-1)
        assertEquals(MainTab.BOTS, sync.onPop()?.tab)
    }

    @Test
    fun aTabAddressGetsTheBotsTabUnderIt() {
        val history = FakeHistory("/pairs")
        HistorySync(history).start()
        assertEquals(listOf("/", "/pairs"), history.paths)
        assertEquals(1, history.index)
    }

    @Test
    fun aReloadComesBackToTheSameStack() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val deep = root.push(AppRoute.Bot(1))
        val deeper = deep.push(AppRoute.TradeDetail(1, 9))
        sync.onAppChanged(deep)
        sync.onAppChanged(deeper)

        // A new page load on the same entry.
        assertEquals(deeper, HistorySync(history).start())
        assertEquals(3, history.entries.size)
    }

    @Test
    fun anAddressTypedInIsShownAndGetsASnapshot() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        sync.start()
        history.type("/settings")
        val shown = sync.onPop()
        assertEquals(listOf(null, AppRoute.Settings), shown?.routes)
        assertEquals(shown, HistorySync(history).start())
    }

    @Test
    fun aStackReplacedInOneGoReplacesTheEntry() {
        // A deep link: back to the root, then Notifications on top.
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.push(AppRoute.Bot(2)))
        val notifications = root.push(AppRoute.Notifications())
        sync.onAppChanged(notifications)
        assertNull(sync.onPop())
        assertEquals(listOf("/", "/notifications"), history.paths)
    }

    @Test
    fun aDetailSwappedDropsTheOldDetailsForwardEntries() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val bot = root.push(AppRoute.Bot(2))
        val trade = bot.push(AppRoute.TradeDetail(2, 3))
        sync.onAppChanged(bot)
        sync.onAppChanged(trade)
        sync.onAppChanged(trade.push(AppRoute.Chart(2, "SOL/USDT")))
        sync.onAppChanged(trade)
        assertNull(sync.onPop())

        // The list pane opens another trade in its place.
        sync.onAppChanged(bot.push(AppRoute.TradeDetail(2, 4)))
        assertNull(sync.onPop())
        assertEquals(listOf("/", "/bot/2", "/bot/2/trade/4"), history.paths)
        assertEquals(2, history.index)
    }

    private fun NavSnapshot.withDetail(route: AppRoute) =
        NavSnapshot(listOf(entries.first(), StackEntry.of(route)), tab, detailWithRoot = true)

    @Test
    fun aTabsOwnDetailSharesTheTabsEntry() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        val first = root.withDetail(AppRoute.Bot(1))
        sync.onAppChanged(first)
        assertEquals(listOf("/bot/1"), history.paths)
        // Another bot from the list: the same entry.
        val second = root.withDetail(AppRoute.Bot(2))
        sync.onAppChanged(second)
        assertEquals(listOf("/bot/2"), history.paths)
        // What the bot opens is an entry, and the browser's back closes it.
        sync.onAppChanged(second.push(AppRoute.TradeDetail(2, 3)))
        assertEquals(listOf("/bot/2", "/bot/2/trade/3"), history.paths)
        history.browse(-1)
        assertEquals(second.entries, sync.onPop()?.entries)
        assertEquals(0, history.pendingPops)
    }

    @Test
    fun theBrowsersBackFromPairsWithItsChartGoesToBots() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val root = sync.start()
        sync.onAppChanged(root.withDetail(AppRoute.Bot(2)))
        val pairs = root.copy(tab = MainTab.PAIRS)
        sync.onAppChanged(pairs)
        sync.onAppChanged(pairs.withDetail(AppRoute.Chart(1, "BTC/USDT")))
        assertEquals(listOf("/", "/bot/1/chart?pair=BTC%2FUSDT"), history.paths)
        assertEquals(0, history.pendingPops)

        history.browse(-1)
        val bots = sync.onPop()
        assertEquals(MainTab.BOTS, bots?.tab)
        // Bots opens its bot again: still one step from the start, not a trap.
        sync.onAppChanged(root.withDetail(AppRoute.Bot(2)))
        assertEquals(0, history.index)
        assertEquals("/bot/2", history.path)
    }

    @Test
    fun aDetailWithAnEntryOfItsOwnKeepsItWhenTheWindowWidens() {
        val history = FakeHistory()
        val sync = HistorySync(history)
        val bot = sync.start().push(AppRoute.Bot(1))
        sync.onAppChanged(bot)
        val trade = bot.push(AppRoute.TradeDetail(1, 2)).copy(detailWithRoot = true)
        sync.onAppChanged(trade)
        assertEquals(listOf("/", "/bot/1", "/bot/1/trade/2"), history.paths)
        assertEquals(0, history.pendingPops)
    }
}
