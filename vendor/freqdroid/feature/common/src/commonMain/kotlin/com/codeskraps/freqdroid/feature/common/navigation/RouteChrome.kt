package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.ui.tabRootWindowInsets

/**
 * What a platform draws around a route's content: the bar from the screen's [ProvideChrome],
 * with a back button on a pushed screen. Android (and the web) draw [MaterialRouteChrome];
 * iPhone draws nothing here, as SwiftUI shows the native bar (`IosShell.kt`).
 */
@Composable
expect fun PlatformRouteChrome(route: AppRoute, content: @Composable () -> Unit)

/**
 * Set where the bar is Material's: a screen of panes may then hide it ([ScreenChrome.barHidden])
 * and draw its chrome over one pane with [PaneBar], so its panes' bars share a row. Null where the
 * platform draws the bar (SwiftUI): the screen leaves it there.
 */
val LocalPaneBar = staticCompositionLocalOf<PaneBarHost?> { null }

/** [onBack] is the bar's back button, null when the screen has none. */
class PaneBarHost(val onBack: (() -> Unit)?)

/** A [PaneBar]'s height, the Material top bar's, which a pane beside the screen has. */
val PaneBarHeight = 64.dp

/** [chrome] as the bar of one pane rather than of the screen ([LocalPaneBar]). */
@Composable
fun PaneBar(chrome: ScreenChrome, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(PaneBarHeight)
            .padding(start = if (onBack != null) 4.dp else 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) BackButton(onBack)
        Box(Modifier.weight(1f)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge) { ChromeTitle(chrome) }
        }
        // Closer than the top bar's 48 dp, to leave a narrow pane's title some room.
        chrome.items.forEach { ChromeItemButton(it, Modifier.width(40.dp)) }
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
    }
}

/**
 * The Material top bar of a route, from its [ScreenChrome], in a Scaffold that applies the
 * window insets: none at the bottom on a tab root, which runs behind the bottom bar (see
 * [tabRootWindowInsets]). Content has no top bar of its own and doesn't apply insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialRouteChrome(route: AppRoute, content: @Composable () -> Unit) {
    val navigator = LocalAppNavigator.current
    val canPop = LocalRouteCanPop.current && !LocalPaneStaysOpen.current
    var chrome by remember { mutableStateOf(ScreenChrome.EMPTY) }
    val holder = remember { ChromeHolder { chrome = it } }

    val hasBack = !route.isTabRoot && canPop
    // Remembered: the local is static, so a new host would recompose the whole screen.
    val paneBar = remember(navigator, hasBack) { PaneBarHost(if (hasBack) navigator::pop else null) }

    CompositionLocalProvider(LocalChromeSink provides holder::publish, LocalPaneBar provides paneBar) {
        Scaffold(
            contentWindowInsets = tabRootWindowInsets(),
            topBar = {
                // Nothing until the screen has published (its first frame), or when it hides it.
                if (!chrome.barHidden && chrome != ScreenChrome.EMPTY) {
                    val barColor = chrome.barColor
                    TopAppBar(
                        title = { ChromeTitle(chrome) },
                        colors = if (barColor != null) {
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = barColor,
                                scrolledContainerColor = barColor
                            )
                        } else {
                            TopAppBarDefaults.topAppBarColors()
                        },
                        navigationIcon = { paneBar.onBack?.let { BackButton(it) } },
                        actions = { chrome.items.forEach { ChromeItemButton(it) } }
                    )
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { content() }
        }
    }
}

@Composable
private fun ChromeTitle(chrome: ScreenChrome) {
    val line = chrome.subtitleLine()
    if (line == null) {
        TitleText(chrome)
    } else {
        Column {
            TitleText(chrome)
            Row(verticalAlignment = Alignment.CenterVertically) {
                line.before?.let { SubtitleText(it, Modifier.weight(1f, fill = false)) }
                line.dot?.let { dot ->
                    if (line.before != null) Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(7.dp).background(dot, CircleShape))
                    if (line.after != null) Spacer(Modifier.width(5.dp))
                }
                line.after?.let { SubtitleText(it) }
            }
        }
    }
}

@Composable
private fun SubtitleText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** The bar's title; a pair as [pairAnnotated] draws it everywhere else. */
@Composable
private fun TitleText(chrome: ScreenChrome) {
    if (chrome.titleIsPair) {
        Text(pairAnnotated(chrome.title, pairQuoteColor()), maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else {
        Text(chrome.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChromeItemButton(item: ChromeItem, modifier: Modifier = Modifier) {
    when (item) {
        is ChromeAction -> IconButton(onClick = item.onClick, modifier = modifier, enabled = item.enabled) {
            val tint = if (item.destructive) MaterialTheme.colorScheme.error else LocalContentColor.current
            if (item.badge > 0) {
                BadgedBox(badge = { Badge { Text(item.badge.toString()) } }) {
                    Icon(item.icon.imageVector, contentDescription = item.label, tint = tint)
                }
            } else {
                Icon(item.icon.imageVector, contentDescription = item.label, tint = tint)
            }
        }
        is ChromeMenu -> {
            var expanded by remember { mutableStateOf(false) }
            Box {
                val icon = item.icon
                if (icon != null) {
                    IconButton(onClick = { expanded = true }, modifier = modifier) {
                        Icon(icon.imageVector, contentDescription = item.label)
                    }
                } else {
                    TextButton(onClick = { expanded = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = item.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp)
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                    }
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    item.items.forEach { entry ->
                        if (entry.dividerBefore) HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = entry.label,
                                    color = if (entry.destructive) MaterialTheme.colorScheme.error
                                    else LocalContentColor.current
                                )
                            },
                            enabled = entry.enabled,
                            trailingIcon = if (entry.checked == true) {
                                { Icon(Icons.Default.Check, contentDescription = "Selected") }
                            } else null,
                            onClick = {
                                expanded = false
                                entry.onClick()
                            }
                        )
                    }
                }
            }
        }
    }
}

/** What a [ChromeIcon] draws, in the bar and wherever a screen draws its own buttons. */
val ChromeIcon.imageVector: ImageVector
    get() = when (this) {
        ChromeIcon.AmountsShown -> Icons.Default.Visibility
        ChromeIcon.AmountsHidden -> Icons.Default.VisibilityOff
        ChromeIcon.Add -> Icons.Default.Add
        ChromeIcon.Chart -> Icons.Default.CandlestickChart
        ChromeIcon.Compare -> Icons.Default.Compare
        ChromeIcon.Delete -> Icons.Default.Delete
        ChromeIcon.Download -> Icons.Default.Download
        ChromeIcon.Done -> Icons.Default.Check
        ChromeIcon.Filter -> Icons.Default.FilterList
        ChromeIcon.More -> Icons.Default.MoreVert
        ChromeIcon.Notifications -> Icons.Default.Notifications
        ChromeIcon.Pause -> Icons.Default.Pause
        ChromeIcon.Play -> Icons.Default.PlayArrow
        // Hyprr's indicators button.
        ChromeIcon.PlotSettings -> Icons.Default.Tune
        ChromeIcon.Refresh -> Icons.Default.Refresh
        ChromeIcon.ScrollToBottom -> Icons.Default.ArrowDownward
        ChromeIcon.Settings -> Icons.Default.Settings
        ChromeIcon.Timeframe -> Icons.Default.Schedule
        ChromeIcon.Trade -> Icons.Default.SwapHoriz
    }
