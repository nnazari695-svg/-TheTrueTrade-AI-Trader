package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.feature.common.navigation.titleBotId
import com.codeskraps.freqdroid.feature.common.navigation.titleWith
import kotlinx.browser.document
import kotlinx.browser.window
import org.koin.compose.koinInject
import org.w3c.dom.events.Event

internal actual fun platformNavHistory(): NavHistory? = BrowserNavHistory(HistorySync(WindowHistory))

/**
 * The web's [NavHistory]: the address bar shows the screen (`#/bot/3/chart?pair=…`, see
 * `RoutePath.kt`), and the browser's back and forward, a reload and a shared link work.
 * [HistorySync] decides; this connects it to `window` and to the stack.
 */
private class BrowserNavHistory(private val sync: HistorySync) : NavHistory {

    /** The bots' names by id, for the title of a bot's screens; empty until they're read. */
    private var botNames: Map<Long, String> = emptyMap()

    override fun start(): NavSnapshot = sync.start().also { showTitle(it) }

    private fun showTitle(snapshot: NavSnapshot) {
        val route = snapshot.route
        document.title = route.titleWith(route.titleBotId?.let { botNames[it] })
    }

    @Composable
    override fun Sync(backStack: SnapshotStateList<StackEntry>, tab: MutableState<MainTab>, tabKeepsDetail: () -> Boolean) {
        // The app → the history: a push, a pop (the app's back arrow, Escape), a tab.
        val keepsDetail by rememberUpdatedState(tabKeepsDetail)
        LaunchedEffect(backStack, tab) {
            snapshotFlow { NavSnapshot(backStack.toList(), tab.value, detailWithRoot = keepsDetail()) }.collect {
                sync.onAppChanged(it)
                showTitle(it)
            }
        }
        // A bot's name in its screens' title, also once the bots are read or one is renamed.
        val bots = koinInject<BotLocalDataSource>()
        LaunchedEffect(bots, backStack, tab) {
            bots.observeBots().collect { list ->
                botNames = list.associate { it.id to it.name }
                showTitle(NavSnapshot(backStack.toList(), tab.value))
            }
        }
        // The history → the app: back, forward, an address typed in.
        val listener = remember(backStack, tab) {
            { _: Event ->
                val target = sync.onPop()
                if (target != null) show(target, backStack, tab)
                // Also after the history's own back (the rail over a pushed screen): the browser
                // may put back the title of the entry it landed on.
                showTitle(NavSnapshot(backStack.toList(), tab.value))
                Unit
            }
        }
        DisposableEffect(listener) {
            window.addEventListener("popstate", listener)
            onDispose { window.removeEventListener("popstate", listener) }
        }
    }

    /** Shows [target]: the entries it shares with the stack stay (with their state), the rest change. */
    private fun show(target: NavSnapshot, backStack: SnapshotStateList<StackEntry>, tab: MutableState<MainTab>) {
        val keep = backStack.zip(target.entries).takeWhile { (a, b) -> a.id == b.id }.size
        while (backStack.size > keep) backStack.removeAt(backStack.lastIndex)
        backStack.addAll(target.entries.drop(keep))
        tab.value = target.tab
    }
}

/** `window.history` and the address after `#`. */
private object WindowHistory : BrowserHistory {
    override val state: String? get() = historyStateString()

    override val path: String get() = window.location.hash.removePrefix("#").ifEmpty { "/" }

    override fun push(state: String, path: String) = window.history.pushState(state.toJsString(), "", "#$path")

    override fun replace(state: String, path: String) = window.history.replaceState(state.toJsString(), "", "#$path")

    override fun go(delta: Int) = window.history.go(delta)
}

/** The current history entry's state when it's a string (ours are), else null. */
private fun historyStateString(): String? = js("typeof history.state === 'string' ? history.state : null")
