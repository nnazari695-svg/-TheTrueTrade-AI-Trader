package com.codeskraps.freqdroid.feature.dashboard.botcomparison

import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.navigation.openBeside
import com.codeskraps.freqdroid.domain.model.BotStatus
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.rememberNotificationsAction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.codeskraps.freqdroid.feature.common.navigation.rememberHideAmountsAction
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.KeepDetailOpen
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.totalsByCurrency

/**
 * The Bots tab: the totals in a band across the top, its colour running up behind the bar and
 * the status bar, then a card per bot scrolling below it; or "No enabled bots" with a button to
 * add one. Syncs while it is on screen.
 */
@Composable
fun BotComparisonContent() {
    val viewModel = rememberViewModel<DashboardViewModel>()
    val state by viewModel.state.collectAsState()
    val navigator = LocalAppNavigator.current

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    // On a wide window a bot is always beside the list, the first to start with.
    KeepDetailOpen(
        routes = remember(state.botStats) { state.botStats.map { AppRoute.Bot(it.bot.id) } },
        settled = !state.isLoading,
        replaces = { it is AppRoute.Bot }
    )

    val hideAmounts = rememberHideAmountsAction()

    ProvideChrome(
        ScreenChrome(
            // The summary band sits right under the bar, so the bar names it.
            title = if (state.botStats.isNotEmpty()) "Summary" else "Bots",
            items = listOfNotNull(
                hideAmounts.takeIf { state.botStats.isNotEmpty() },
                rememberNotificationsAction(),
                ChromeAction(
                    icon = ChromeIcon.Settings,
                    label = "Settings",
                    onClick = { navigator.push(AppRoute.Settings) }
                ).takeUnless { LocalWideShell.current }
            ),
            // The band's colour runs up into the bar, so the whole top is the summary.
            barColor = summaryBandColor().takeIf { state.botStats.isNotEmpty() }
        )
    )

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.botStats.isNotEmpty()) {
            BotSummaryBand(state.botStats, state.openTrades)
        }
        state.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        BotList(
            botStats = state.botStats,
            openTrades = state.openTrades,
            isLoading = state.isLoading,
            onBotClick = { bot -> navigator.push(AppRoute.Bot(bot.id)) },
            onAddBot = { navigator.push(AppRoute.BotSetup()) }
        )
    }
}

@Composable
private fun BotList(
    botStats: List<BotStats>,
    openTrades: List<Trade>,
    isLoading: Boolean,
    onBotClick: (Bot) -> Unit,
    onAddBot: () -> Unit
) {
    if (botStats.isEmpty()) {
        if (isLoading) {
            FreqDroidSpinner(Modifier.fillMaxSize())
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "No enabled bots",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onAddBot, modifier = Modifier.padding(top = 16.dp)) {
                    Text("Add bot")
                }
            }
        }
        return
    }

    // A card per bot (Hyprr's wallet list), under the totals band. The list scrolls behind the
    // bottom bar; the end padding lets the last card clear it.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + LocalBottomBarPadding.current
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(botStats, key = { it.bot.id }) { stats ->
            Box(Modifier.openBeside(AppRoute.Bot(stats.bot.id), CardDefaults.shape)) {
                BotStatsCard(
                    stats = stats,
                    openTrades = openTrades.filter { it.botId == stats.bot.id },
                    onClick = { onBotClick(stats.bot) }
                )
            }
        }
    }
}

@Composable
private fun BotStatsCard(stats: BotStats, openTrades: List<Trade>, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val openProfitColor = if (stats.openProfitAbs >= 0) ColorProfit else ColorLoss
    val closedProfitColor = if (stats.closedProfitAbs >= 0) ColorProfit else ColorLoss

    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), colors = freqCardColors()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stats.bot.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (stats.isLive) "Live" else "Dry",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stats.isLive) ColorProfit else muted,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.width(6.dp))
                    // Whether the bot answers: green, or red when it's offline or refuses the login.
                    Box(
                        Modifier.size(7.dp).background(
                            if (stats.status == BotStatus.ONLINE) ColorProfit else ColorLoss,
                            CircleShape
                        )
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatCell(
                    label = "All Trades",
                    value = stats.totalTrades.toString(),
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatCell(
                    label = openLabel(openTrades),
                    value = "${stats.openCount}/${stats.maxCount}",
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatCell(
                    label = "W/L",
                    value = "${stats.winningTrades}/${stats.losingTrades}",
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Open Profit",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${fmt2(stats.openProfitRatio * 100)}%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = openProfitColor
                    )
                    Text(
                        text = "(${fmtMoney(stats.openProfitAbs, stats.stakeCurrency)} ${stats.stakeCurrency})",
                        style = MaterialTheme.typography.bodySmall,
                        color = openProfitColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Closed Profit",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${fmt2(stats.closedProfitRatio * 100)}%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = closedProfitColor
                    )
                    Text(
                        text = "(${fmtMoney(stats.closedProfitAbs, stats.stakeCurrency)} ${stats.stakeCurrency})",
                        style = MaterialTheme.typography.bodySmall,
                        color = closedProfitColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Balance",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted
                )
                Text(
                    text = "${fmtMoney(stats.balance, stats.stakeCurrency)} ${stats.stakeCurrency}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/**
 * The totals over every enabled bot, as a full-width band in the summary colour, right under the
 * bar, which takes the same colour (`ScreenChrome.barColor`). Its text lines up with the bot
 * cards' below.
 */
/**
 * The summary band's (and its bar's) colour: the secondary container on the dark theme. On the
 * light one that is a loud cyan across the whole top, so it's the primary container halfway to
 * the page's background instead.
 */
@Composable
private fun summaryBandColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (scheme.surface.luminance() > 0.5f) lerp(scheme.surface, scheme.primaryContainer, 0.5f)
    else scheme.secondaryContainer
}

@Composable
private fun BotSummaryBand(botStats: List<BotStats>, openTrades: List<Trade>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // Money totals are per stake currency: a USDT bot and a BTC bot can't be summed.
    val totalOpenProfit = totalsByCurrency(botStats, { it.stakeCurrency }, { it.openProfitAbs })
    val totalClosedProfit = totalsByCurrency(botStats, { it.stakeCurrency }, { it.closedProfitAbs })
    val totalBalance = totalsByCurrency(botStats, { it.stakeCurrency }, { it.balance })
    val liveBalance = totalsByCurrency(botStats.filter { it.isLive }, { it.stakeCurrency }, { it.balance })
    val totalWins = botStats.sumOf { it.winningTrades }
    val totalLosses = botStats.sumOf { it.losingTrades }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = summaryBandColor()
    ) {
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatCell(
                    label = "All Trades",
                    value = botStats.sumOf { it.totalTrades }.toString(),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                StatCell(
                    label = openLabel(openTrades.filter { t -> botStats.any { it.bot.id == t.botId } }),
                    value = botStats.sumOf { it.openCount }.toString(),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                StatCell(
                    label = "W/L",
                    value = "$totalWins/$totalLosses",
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Open Profit",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                CurrencyTotalsText(totalOpenProfit)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Closed Profit",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                CurrencyTotalsText(totalClosedProfit)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted
                )
                Column(horizontalAlignment = Alignment.End) {
                    totalBalance.forEach { total ->
                        Text(
                            text = "${fmtMoney(total.amount, total.currency)} ${total.currency}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    liveBalance.forEach { live ->
                        val all = totalBalance.firstOrNull { it.currency == live.currency }?.amount
                        if (live.amount > 0.0 && live.amount != all) {
                            Text(
                                text = "${fmtMoney(live.amount, live.currency)} ${live.currency} (live)",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One line per stake currency, right-aligned; a single line when all bots share one. */
@Composable
private fun CurrencyTotalsText(totals: List<CurrencyAmount>) {
    Column(horizontalAlignment = Alignment.End) {
        totals.ifEmpty { listOf(CurrencyAmount("", 0.0)) }.forEach { total ->
            Text(
                text = "${fmtMoney(total.amount, total.currency)} ${total.currency}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (total.amount >= 0) ColorProfit else ColorLoss
            )
        }
    }
}

/**
 * "Open", or "Open · 2 filled" when some open trades are still waiting for their entry order:
 * the count stays FreqTrade's (they take max_open_trades slots), the label says how many hold a position.
 */
private fun openLabel(openTrades: List<Trade>): String =
    if (openTrades.none { it.isPendingEntry }) "Open"
    else "Open · ${openTrades.count { !it.isPendingEntry }} filled"

@Composable
internal fun StatCell(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = TextAlign.Center
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

