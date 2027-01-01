package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.StatsRowItem
import com.codeskraps.freqdroid.feature.common.ui.StatsScale
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.ui.signColor
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.todayUtcDateParts
import com.codeskraps.freqdroid.feature.common.util.utcDateParts


/**
 * Stats → Market: how the pairs the bots traded moved since their first trade, against what the
 * bots made, together and pair by pair. From the trades' own prices ([market]). A pair's row
 * opens its screen ([onPairClick]).
 *
 * A backtest has every candle: with its [run] the totals are two charts, as wide as the page. The
 * rest keeps to [readableWidth].
 */
@Composable
internal fun MarketPage(viewModel: MarketViewModel, run: RunMarketViewModel?, readableWidth: Dp, onPairClick: (String) -> Unit) {
    LifecycleResumeEffect(viewModel) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }
    val state by viewModel.state.collectAsState()
    val market = state.market
    val isBacktest = LocalBacktest.current != null
    val charts = run?.let { it.state.collectAsState().value }
    if (state.isLoading) return FreqDroidSpinner(Modifier.fillMaxSize())
    // A run without a trade still has a market.
    if (market == null && charts?.hasMarket != true && charts?.isLoading != true) return CenteredNote("No trades")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Both charts, and the table's beginning, on a screen; on a low one they scroll.
        val chartHeight = (maxHeight * 0.32f).coerceIn(150.dp, 340.dp)
        val readable = Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = readableWidth)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp + LocalBottomBarPadding.current)
        ) {
            if (charts?.hasMarket == true) item {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)) {
                    RunMarketCharts(charts, run::setWindow, chartHeight)
                    Note(
                        "Market: every pair the backtest could trade, the same share in each. Backtest: its wallet, open trades included.",
                        Modifier.padding(top = 8.dp)
                    )
                }
            }
            // A long run's is tens of MB: the table doesn't wait for it.
            if (charts?.isLoading == true) item {
                Column(Modifier.fillMaxWidth().height(chartHeight * 2), Arrangement.Center, Alignment.CenterHorizontally) {
                    FreqDroidSpinner()
                    Note("Getting the market's chart. A long backtest's can take a while.", Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
                }
            }
            if (market == null) return@LazyColumn
            item { CurrencyRow(state.currencies, state.currency, viewModel::setCurrency, readable.padding(horizontal = 16.dp)) }
            if (charts?.hasMarket != true && charts?.isLoading != true) item {
                Column(readable) {
                    MarketTotals(market, state)
                    Note(
                        if (isBacktest) "Market: the average move of the pairs traded, each from its first trade to its last. Backtest: its return on the starting balance."
                        else "Market: the average move of the pairs traded, each since its first trade. Bot: its return on the starting capital, with open trades.",
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                    if (charts?.failed == true) {
                        TextButton(onClick = run::load, modifier = Modifier.padding(horizontal = 4.dp)) { Text("Couldn't get the market's chart. Retry") }
                }
                }
            }
            item {
                Column(readable) {
                    Title("By pair")
                    if (charts?.hasMarket == true) Beaten(market)
                    PairRow(AnnotatedString("Pair"), "Held %", if (isBacktest) "Run %" else "Bot %", "Ahead", isHeader = true)
                    HorizontalDivider()
                }
            }
            items(market.pairs, key = { it.pair }) { row ->
                Column(readable) {
                    PairRow(
                        pairAnnotated(row.pair, pairQuoteColor()) + AnnotatedString(if (row.isStale && !state.pricesPending && !isBacktest) " *" else ""),
                        fmt2(row.heldPct),
                        fmt2(row.botPct),
                        signed(row.aheadPct),
                        heldColor = signColor(row.heldPct),
                        botColor = signColor(row.botPct),
                        aheadColor = signColor(row.aheadPct),
                        onClick = { onPairClick(row.pair) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            item {
                Column(readable.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (isBacktest) Note("Held: one stake kept in the pair from its first trade to its last. Run: what the backtest made on the pair with the same stake.")
                    else Note("Held: one stake kept in the pair since its first trade. Bot: what it made on the pair with the same stake.")
                    if (!isBacktest && market.stale > 0 && !state.pricesPending) Note("* No current price: held until its last trade.")
                }
            }
        }
    }
}

/** The grid card: the totals and how many pairs the bot beat. */
@Composable
internal fun MarketPreview(market: Market, state: MarketState, modifier: Modifier) {
    Column(modifier) { MarketTotals(market, state) }
}

/** Performance's table with a row for the market and one for the bot, their changes as bars. */
@Composable
private fun MarketTotals(market: Market, state: MarketState) {
    val bot = state.bot
    val isBacktest = LocalBacktest.current != null
    val marketRow = StatsRow("Market", market.changePct, market.changePct, market.pairs.size)
    val botRow = bot?.let { StatsRow("Bot", it.pct, it.pct, 0) }
    val scale = StatsScale(listOfNotNull(marketRow, botRow))
    StatsRowItem(label = market.sinceMs?.let { "Since ${utcDay(it)}" }.orEmpty(), profitPct = "Change %", profitAbs = "Profit", count = "", isHeader = true)
    HorizontalDivider()
    StatsRowItem(
        label = marketRow.label,
        profitPct = fmt2(market.changePct),
        // What the bot's capital would have made in the pairs, the same in each.
        profitAbs = bot?.let { fmtMoney(it.invested * market.changePct / 100.0, it.currency) } ?: NONE,
        count = "",
        profitColor = signColor(market.changePct),
        bar = scale.barOf(marketRow)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    StatsRowItem(
        label = if (isBacktest) "Backtest" else "Bot",
        profitPct = bot?.let { fmt2(it.pct) } ?: NONE,
        profitAbs = bot?.let { fmtMoney(it.profit, it.currency) } ?: NONE,
        count = "",
        profitColor = bot?.let { signColor(it.pct) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
        bar = botRow?.let(scale::barOf)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (state.pricesPending && !isBacktest) {
        Note("Getting the current prices…", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), MaterialTheme.colorScheme.onSurface)
    } else Beaten(market)
}

@Composable
private fun Beaten(market: Market) = Note(
    "Beat holding on ${market.beaten} of ${market.pairs.size} pairs",
    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    MaterialTheme.colorScheme.onSurface
)

/** "Nov 16", or "Nov 16 2025" in another year. */
private fun utcDay(ms: Long): String = utcDateParts(ms).let { day ->
    "${MONTHS[day.month - 1]} ${day.day}" + if (day.year != todayUtcDateParts().year) " ${day.year}" else ""
}

private fun signed(value: Double): String = fmt2(value).let { if (it.startsWith("-") || it == "0.00") it else "+$it" }

/** A pair and its three figures, as Performance's rows are. */
@Composable
private fun PairRow(
    label: AnnotatedString,
    held: String,
    bot: String,
    ahead: String,
    isHeader: Boolean = false,
    heldColor: Color? = null,
    botColor: Color? = null,
    aheadColor: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    val plain = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = style, fontWeight = weight, color = plain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.5f))
        listOf(held to heldColor, bot to botColor, ahead to aheadColor).forEach { (text, color) ->
            Text(text, style = style, fontWeight = weight, color = color ?: plain, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}
