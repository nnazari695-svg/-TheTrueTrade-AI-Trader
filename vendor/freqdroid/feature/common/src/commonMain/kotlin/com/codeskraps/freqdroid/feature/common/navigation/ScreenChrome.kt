package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** A toolbar icon: a Material icon on Android, an SF Symbol on iPhone (`IosShell.kt`). */
enum class ChromeIcon {
    /** Privacy mode's eye: amounts showing (eye) or hidden (eye struck through). */
    AmountsShown, AmountsHidden,
    Add, Chart, Compare, Delete, Download, Done, Filter, More, Notifications, Pause, Play, PlotSettings, Refresh,
    ScrollToBottom, Settings, Timeframe, Trade
}

/**
 * Something in a screen's toolbar: a button ([ChromeAction]) or a menu ([ChromeMenu]).
 *
 * Equality leaves out the click lambdas: they're new on every recomposition, and comparing them
 * would republish the chrome every frame (on iPhone that rebuilds the native toolbar). Only what
 * shows is compared, so keep handlers stable: push a route, call a ViewModel.
 */
sealed interface ChromeItem

/**
 * A toolbar button. [badge] above 0 shows that count on it (🔔's unread notifications);
 * [destructive] shows it in the error colour.
 */
class ChromeAction(
    val icon: ChromeIcon,
    val label: String,
    val onClick: () -> Unit,
    val badge: Long = 0,
    val enabled: Boolean = true,
    val destructive: Boolean = false
) : ChromeItem {
    override fun equals(other: Any?): Boolean =
        other is ChromeAction && other.icon == icon && other.label == label &&
            other.badge == badge && other.enabled == enabled && other.destructive == destructive

    override fun hashCode(): Int = listOf(icon, label, badge, enabled, destructive).hashCode()
}

/**
 * A toolbar menu. With an [icon] it's an icon button (⋮); without one it shows [label] as text.
 */
class ChromeMenu(
    val label: String,
    val items: List<ChromeMenuItem>,
    val icon: ChromeIcon? = ChromeIcon.More
) : ChromeItem {
    override fun equals(other: Any?): Boolean =
        other is ChromeMenu && other.label == label && other.items == items && other.icon == icon

    override fun hashCode(): Int = listOf(label, items, icon).hashCode()
}

/**
 * A menu entry. [checked] non-null shows a check mark when true (a picker); [destructive] shows
 * it in the error colour; [dividerBefore] starts a new group.
 */
class ChromeMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val checked: Boolean? = null,
    val dividerBefore: Boolean = false
) {
    override fun equals(other: Any?): Boolean =
        other is ChromeMenuItem && other.label == label && other.enabled == enabled &&
            other.destructive == destructive && other.checked == checked &&
            other.dividerBefore == dividerBefore

    override fun hashCode(): Int = listOf(label, enabled, destructive, checked, dividerBefore).hashCode()
}

/**
 * What a screen asks its shell to show above it: a Material top bar on Android, the native
 * navigation bar on iPhone. The back button is the shell's (a pushed screen always has one).
 *
 * [barHidden]: no bar at all; the screen's top is its own (Pairs' search field).
 * [barColor]: the bar's background, status bar included, in place of the screen's; a band of
 * the same colour at the top of the content then reads as one with it (the Bots tab's summary).
 */
class ScreenChrome(
    val title: String,
    /** A second, smaller line under [title] (the Bot screen's state and last update). */
    val subtitle: String? = null,
    /**
     * A small dot after [subtitle], then [subtitleAfterDot]: the Bot screen's "Running ● 8s ago",
     * its connection (green answers, red doesn't) between its state and its last update.
     */
    val subtitleDot: Color? = null,
    /** More of the second line, after [subtitleDot], or after " · " when there's no dot. */
    val subtitleAfterDot: String? = null,
    val items: List<ChromeItem> = emptyList(),
    val barHidden: Boolean = false,
    val barColor: Color? = null,
    /** [title] is a pair ("BTC/USDT"): drawn as everywhere else, the quote smaller and dimmed. */
    val titleIsPair: Boolean = false
) {
    override fun equals(other: Any?): Boolean =
        other is ScreenChrome && other.title == title && other.subtitle == subtitle &&
            other.subtitleDot == subtitleDot && other.subtitleAfterDot == subtitleAfterDot &&
            other.items == items && other.barHidden == barHidden && other.barColor == barColor &&
            other.titleIsPair == titleIsPair

    override fun hashCode(): Int = listOf(title, subtitle, subtitleDot, subtitleAfterDot, items, barHidden, barColor, titleIsPair).hashCode()

    /** This chrome with no bar: the screen draws it over one of its panes ([PaneBar]). */
    fun hidden(): ScreenChrome = ScreenChrome(title = title, barHidden = true)

    companion object {
        /** Before a screen has published its chrome. */
        val EMPTY = ScreenChrome(title = "")
    }
}

/** Where a screen's [ProvideChrome] goes; installed by the shell around each route. */
val LocalChromeSink = staticCompositionLocalOf<(ScreenChrome) -> Unit> { {} }

/**
 * Publishes the screen's chrome, after every composition. The shell keeps it only when it
 * changed (equality above), so a screen can call this unconditionally.
 */
@Composable
fun ProvideChrome(chrome: ScreenChrome) {
    val sink = LocalChromeSink.current
    SideEffect { sink(chrome) }
}

/**
 * Between a screen's [ProvideChrome] and the platform's bar. [publish] keeps the newest chrome
 * every time but calls [onChanged] only when what shows changed, and what it hands over clicks
 * through to the newest handlers. So a handler that reads live state (the Bot screen's Chart
 * opens the first open pair) is never stale, though equality leaves lambdas out.
 */
class ChromeHolder(private val onChanged: (ScreenChrome) -> Unit) {
    private var latest: ScreenChrome = ScreenChrome.EMPTY
    private var shown: ScreenChrome? = null

    fun publish(next: ScreenChrome) {
        latest = next
        if (next != shown) {
            shown = next
            onChanged(next.forwardingTo { latest })
        }
    }
}

/** This chrome with every click looked up, by position, in [current] when it happens. */
private fun ScreenChrome.forwardingTo(current: () -> ScreenChrome): ScreenChrome =
    ScreenChrome(
        title = title,
        subtitle = subtitle,
        subtitleDot = subtitleDot,
        subtitleAfterDot = subtitleAfterDot,
        barHidden = barHidden,
        barColor = barColor,
        titleIsPair = titleIsPair,
        items = items.mapIndexed { i, item ->
            when (item) {
                is ChromeAction -> ChromeAction(
                    icon = item.icon,
                    label = item.label,
                    onClick = { (current().items.getOrNull(i) as? ChromeAction)?.onClick?.invoke() },
                    badge = item.badge,
                    enabled = item.enabled,
                    destructive = item.destructive
                )
                is ChromeMenu -> ChromeMenu(
                    label = item.label,
                    icon = item.icon,
                    items = item.items.mapIndexed { j, entry ->
                        ChromeMenuItem(
                            label = entry.label,
                            onClick = {
                                (current().items.getOrNull(i) as? ChromeMenu)?.items?.getOrNull(j)?.onClick?.invoke()
                            },
                            enabled = entry.enabled,
                            destructive = entry.destructive,
                            checked = entry.checked,
                            dividerBefore = entry.dividerBefore
                        )
                    }
                )
            }
        }
    )

/**
 * The second line as the bars draw it: before the dot, the dot, after it. Without a dot the two
 * texts join with " · " into [SubtitleLine.before]. Null when there's no second line.
 */
fun ScreenChrome.subtitleLine(): SubtitleLine? {
    val before = subtitle?.takeIf { it.isNotEmpty() }
    val after = subtitleAfterDot?.takeIf { it.isNotEmpty() }
    val dot = subtitleDot
    if (dot == null) {
        val joined = listOfNotNull(before, after).joinToString(" · ").ifEmpty { null } ?: return null
        return SubtitleLine(joined, null, null)
    }
    return SubtitleLine(before, dot, after)
}

class SubtitleLine(val before: String?, val dot: Color?, val after: String?)
