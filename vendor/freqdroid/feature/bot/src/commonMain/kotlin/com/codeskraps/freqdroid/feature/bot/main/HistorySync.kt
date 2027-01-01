package com.codeskraps.freqdroid.feature.bot.main

import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.path
import com.codeskraps.freqdroid.feature.common.navigation.routeFromPath
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the main back stack shows: its [entries] ([StackEntry.Main] first) and the bar's [tab].
 * Each browser history entry keeps one, so back, forward and a reload bring it back.
 *
 * [tabOverBots] is the history's, not the app's: Pairs or Stats is an entry of its own over the
 * Bots tab's, so back on it goes to Bots, as on Android. False for the Bots tab, and for a tab
 * whose entry has nothing of the app's under it (an address typed in).
 *
 * [detailWithRoot]: the first screen on the root is the tab's own detail, always beside its list
 * on a wide window (`isTabDetail`), so the two are one history entry. The root alone would be a
 * step back to nothing: the tab opens a detail again at once.
 */
@Serializable
internal data class NavSnapshot(val entries: List<StackEntry>, val tab: MainTab, val tabOverBots: Boolean = false, val detailWithRoot: Boolean = false) {
    /** The address: the top route's, or the tab's when nothing is pushed. */
    val route: AppRoute get() = entries.last().route ?: tab.route

    /** Whether this shows what [other] shows: the same tab and screens, whatever the history under them. */
    fun shows(other: NavSnapshot) = tab == other.tab && entries.map { it.id } == other.entries.map { it.id }

    /**
     * The history entries this is the top of, in order: the Bots tab's under a tab over it, then
     * the tab's root (with its own detail: [detailWithRoot]) and each screen pushed on it.
     */
    val chain: List<NavSnapshot>
        get() = (if (tabOverBots) listOf(BotsRoot) else emptyList()) +
            ((if (detailWithRoot && entries.size > 1) 2 else 1)..entries.size).map { n -> copy(entries = entries.take(n)) }

    companion object {
        /** The Bots tab with nothing pushed. */
        val BotsRoot = NavSnapshot(listOf(StackEntry.Main), MainTab.BOTS)

        /**
         * The snapshot for an address: its tab (over the Bots tab), or the Bots tab with its
         * route pushed (the Backtest tab for a backtest's). Unknown is Bots.
         */
        fun of(path: String): NavSnapshot {
            val route = routeFromPath(path) ?: AppRoute.Bots
            val tab = MainTab.entries.firstOrNull { it.route == route }
            return if (tab != null) NavSnapshot(listOf(StackEntry.Main), tab, tabOverBots = tab != MainTab.BOTS)
            else {
                val home = if (route.isOfBacktest) MainTab.BACKTEST else MainTab.BOTS
                NavSnapshot(listOf(StackEntry.Main, StackEntry.of(route)), home, tabOverBots = home != MainTab.BOTS)
            }
        }
    }
}

/** A saved backtest, or something opened from one. */
private val AppRoute.isOfBacktest: Boolean
    get() = this is AppRoute.BacktestResult || this is AppRoute.BacktestRow || this is AppRoute.BacktestTrade ||
        this is AppRoute.BacktestCompare || this is AppRoute.BacktestChart || this is AppRoute.BacktestNew ||
        this is AppRoute.BacktestCandles

/** The browser's session history, as [HistorySync] uses it (`window.history` on the web). */
internal interface BrowserHistory {
    /** What [push] or [replace] stored in the current entry; null for one the app didn't make. */
    val state: String?

    /** The address after `#`. */
    val path: String

    fun push(state: String, path: String)
    fun replace(state: String, path: String)
    fun go(delta: Int)
}

/**
 * Keeps the browser's history in step with the main back stack, both ways: a screen pushed is a
 * history entry, back in the app goes back in the history, and the browser's back and forward
 * (or an address typed in) change the stack. Pairs and Stats are an entry over the Bots tab's
 * ([NavSnapshot.tabOverBots]), so the browser's back on them goes to Bots, as the app's does.
 * Pure logic; the web's `BrowserNavHistory` calls it.
 */
internal class HistorySync(private val history: BrowserHistory) {

    /** What the history shows now, as far as this knows. */
    private lateinit var mirrored: NavSnapshot

    /** `popstate`s still to come from [BrowserHistory.go] calls of this class's own. */
    private var ownPops = 0

    /** What to write once the popstate of this class's own [BrowserHistory.go] comes. */
    private var afterOwnPop: List<NavSnapshot> = emptyList()

    /** Whether [afterOwnPop] is all pushed, rather than its first replacing the entry landed on. */
    private var afterOwnPopPushAll = true

    /**
     * Where the app starts: the current entry's snapshot (a reload, or back into the app from
     * another site), else the address's. An address with a route, Pairs or Stats gets the Bots tab
     * under it, so back from a shared link stays in the app.
     */
    fun start(): NavSnapshot {
        val saved = decode(history.state)
        val start = saved ?: NavSnapshot.of(history.path)
        if (saved == null) write(start.chain, replaceFirst = true)
        mirrored = start
        return start
    }

    /** What the app changed to while a [BrowserHistory.go] was under way; followed once it lands. */
    private var waiting: NavSnapshot? = null

    /** The app changed its stack or tab ([now]): the history follows. */
    fun onAppChanged(now: NavSnapshot) {
        // `go` is asynchronous: an entry pushed before it lands would be one too high. The Pairs
        // tab opens its first pair right after the rail went back over a pushed screen.
        if (ownPops > 0) {
            waiting = now
            return
        }
        if (now.shows(mirrored)) return
        val overBots = when {
            now.tab == MainTab.BOTS -> false
            now.tab == mirrored.tab -> mirrored.tabOverBots
            // Another tab: over the Bots tab's entry when the history has it.
            else -> mirrored.tab == MainTab.BOTS || mirrored.tabOverBots
        }
        // A detail that had an entry of its own (opened in a narrow window) keeps it.
        val sameDetail = now.tab == mirrored.tab && now.entries.getOrNull(1)?.id == mirrored.entries.getOrNull(1)?.id
        val detailWithRoot = now.entries.size > 1 && (if (sameDetail) mirrored.detailWithRoot else now.detailWithRoot)
        val target = now.copy(tabOverBots = overBots, detailWithRoot = detailWithRoot)
        val was = mirrored.chain
        val will = target.chain
        val common = was.zip(will).takeWhile { (a, b) -> a.shows(b) }.size
        val leave = was.size - common
        when {
            // Screens pushed (or a tab over Bots): an entry each.
            leave == 0 -> write(will.drop(common), replaceFirst = false)
            // Screens popped (or back to Bots from a tab): back that many, so forward brings them again.
            will.size == common -> goBack(leave, then = emptyList())
            // The tab's own detail, opened or swapped: the same entry, with another address.
            detailWithRoot && leave == 1 && will.size == common + 1 -> write(will.drop(common), replaceFirst = true)
            // Something else in their place (a detail swapped, the rail over a pushed screen, a
            // deep link): back to what they share, then the new ones pushed, which also drops
            // the forward entries of what was there.
            common > 0 -> goBack(leave, then = will, pushAll = true, from = common)
            // Nothing shared (an entry typed in under the app's): the first is replaced.
            leave > 1 -> goBack(leave - 1, then = will, pushAll = false, from = 0)
            else -> write(will, replaceFirst = true)
        }
        mirrored = target
    }

    /**
     * The browser moved in its history (`popstate`): what to show now, or null when it was this
     * class's own [BrowserHistory.go]. An entry without a snapshot (an address typed in, a link)
     * is read from its address and gets one.
     */
    fun onPop(): NavSnapshot? {
        if (ownPops > 0) {
            ownPops--
            if (ownPops == 0) {
                write(afterOwnPop, replaceFirst = !afterOwnPopPushAll)
                afterOwnPop = emptyList()
                waiting?.let { waiting = null; onAppChanged(it) }
            }
            return null
        }
        // Typed in, it's an entry of its own: nothing of the app's is under it.
        val target = decode(history.state) ?: NavSnapshot.of(history.path).copy(tabOverBots = false).also {
            history.replace(encode(it), it.route.path)
        }
        mirrored = target
        return target
    }

    /** Back [steps] entries, then [then] from [from] on: all pushed, or the first replacing the entry landed on. */
    private fun goBack(steps: Int, then: List<NavSnapshot>, pushAll: Boolean = true, from: Int = then.size) {
        ownPops++
        afterOwnPop = then.drop(from)
        afterOwnPopPushAll = pushAll
        history.go(-steps)
    }

    /** [snapshots] into the history from the current entry: replacing it first, or all pushed. */
    private fun write(snapshots: List<NavSnapshot>, replaceFirst: Boolean) {
        snapshots.forEachIndexed { i, shown ->
            if (i == 0 && replaceFirst) history.replace(encode(shown), shown.route.path)
            else history.push(encode(shown), shown.route.path)
        }
    }

    private fun encode(snapshot: NavSnapshot) = json.encodeToString(NavSnapshot.serializer(), snapshot)

    private fun decode(state: String?): NavSnapshot? =
        state?.let { runCatching { json.decodeFromString(NavSnapshot.serializer(), it) }.getOrNull() }
            ?.takeIf { it.entries.firstOrNull() == StackEntry.Main }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
