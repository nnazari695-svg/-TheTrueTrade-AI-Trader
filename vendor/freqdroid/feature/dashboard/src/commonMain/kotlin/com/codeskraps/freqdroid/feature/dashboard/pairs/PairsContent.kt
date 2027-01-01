package com.codeskraps.freqdroid.feature.dashboard.pairs

import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.navigation.openBeside
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.theme.dividerColor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.feature.common.ui.PairText
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.KeepDetailOpen
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.ui.BotFilterRow
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SearchField
import com.codeskraps.freqdroid.feature.common.ui.fmtRate
import com.codeskraps.freqdroid.feature.common.ui.parseColorOrNull

/**
 * The Pairs tab, like Hyprr's Tokens: a search field, a chip per bot (All first; only with two
 * or more bots), then a row per bot and pair, open trades first. Each row's badge is its bot's
 * initials, and a tap opens that pair's chart on that bot. With room for two panes a
 * chart is always beside the list, the first row's to start with ([KeepDetailOpen]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PairsContent() {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<PairsViewModel>()
    val state by viewModel.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedBotId by rememberSaveable { mutableStateOf<Long?>(null) }
    // A bot that was turned off or deleted falls back to All.
    val botId = selectedBotId?.takeIf { id -> state.bots.any { it.id == id } }
    val showBotChips = state.bots.size > 1
    val rows = remember(state.botPairs, state.openTrades, state.prices, botId, query, state.positionSort, state.orderSort) {
        buildPairRows(state.botPairs, state.openTrades, botId, query, state.prices, state.positionSort, state.orderSort)
    }

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    // Settled first: pairs with a position go first, and those come after the pairlist.
    KeepDetailOpen(remember(rows) { rows.map { AppRoute.Chart(it.bot.id, it.pair) } }, state.isSettled) { detail ->
        detail is AppRoute.Chart && state.bots.none { it.id == detail.botId }
    }

    // No title bar: the search field is the top of the tab, as on Hyprr's Tokens. The shell
    // already clears the status bar above the content.
    ProvideChrome(ScreenChrome(title = "Pairs", barHidden = true))

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {
        item("search") {
            SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search pairs")
        }
        if (showBotChips) {
            stickyHeader("bots") {
                BotFilterRow(bots = state.bots.map { it.id to it.name }, selectedBotId = botId, onSelect = { selectedBotId = it })
            }
        }
        when {
            state.isLoading -> item("loading") {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                    FreqDroidSpinner()
                }
            }
            rows.isEmpty() -> item("empty") {
                Text(
                    text = if (query.isBlank()) "No pairs yet" else "No pairs match \"$query\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp, start = 16.dp, end = 16.dp),
                )
            }
            else -> items(rows, key = { it.key }) { row ->
                Box(Modifier.openBeside(AppRoute.Chart(row.bot.id, row.pair))) {
                    PairListRow(
                        row = row,
                        showBotName = showBotChips && botId == null,
                        onClick = { navigator.push(AppRoute.Chart(row.bot.id, row.pair)) }
                    )
                }
                HorizontalDivider(color = dividerColor())
            }
        }
    }
}

/**
 * Hyprr's token row for a bot's pair: a badge with the bot's initials in its colour, the pair with its quote
 * dimmed, the bot's name (under All), and on the right the price with its open trades' profit
 * (% and value, as on the trade cards) under it.
 */
@Composable
private fun PairListRow(row: PairRow, showBotName: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // The bot's own colour (Add/Edit Bot), else the theme's primary.
        val badgeColor = parseColorOrNull(row.bot.color) ?: MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(badgeColor.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = botInitials(row.bot.name),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = badgeColor,
                maxLines = 1
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PairText(
                    pair = row.pair,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (row.isLocked) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            val subtitle = buildList {
                if (showBotName) add(row.bot.name)
                if (row.openTrades.size > 1) add("${row.openTrades.size} open trades")
                else if (row.openTrades.singleOrNull()?.isPendingEntry == true) add("Waiting to enter")
                // A resting order on a position (a DCA add, a limit exit): which, and how far.
                if (row.hasPosition) row.closestOrder?.let { order ->
                    order.distanceRatio?.let { add("${if (order.isEntry) "Entry" else "Exit"} ${fmtSignedPct(it * 100)} to fill") }
                }
            }.joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (row.price != null || row.hasOpenTrade) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = row.price?.let { fmtRate(it) } ?: "–",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                val toFill = row.distanceToFill
                if (row.hasPosition) {
                    // As on the open trade card: the % first, then the value in brackets.
                    val color = if (row.profitPct >= 0) ColorProfit else ColorLoss
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${fmt2(row.profitPct)}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = color
                        )
                        Text(
                            text = "  (${fmtMoney(row.profitAbs, quoteCurrency(row.pair))})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = color
                        )
                    }
                } else if (toFill != null) {
                    // Only an entry order waiting: its profit is zero, so say how far it is from filling.
                    Text(
                        text = "${fmtSignedPct(toFill * 100)} to fill",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
