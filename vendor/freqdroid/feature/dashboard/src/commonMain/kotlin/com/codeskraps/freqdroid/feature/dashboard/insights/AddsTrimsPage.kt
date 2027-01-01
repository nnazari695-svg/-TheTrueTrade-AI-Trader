package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.StatsRowItem
import com.codeskraps.freqdroid.feature.common.ui.StatsScale
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.ui.roundTo2
import com.codeskraps.freqdroid.feature.common.ui.signColor
import com.codeskraps.freqdroid.feature.common.util.formatDuration

/**
 * Stats → Adds / trims: closed trades read from their fills, for strategies that add to a position
 * or take it off in parts. Only there when a bot in view can ([ScalingViewModel]). A pair's row
 * opens its screen ([onPairClick]).
 */
@Composable
internal fun AddsTrimsPage(trades: ClosedTradesViewModel, scaling: ScalingViewModel, onPairClick: (String) -> Unit) {
    val state by trades.state.collectAsState()
    val scalingState by scaling.state.collectAsState()
    WithClosedTrades(state) {
        val stats = remember(state.trades, scalingState.fills, scalingState.maxAdds) {
            addsTrims(state.trades, scalingState.fills, scalingState.maxAdds)
        }
        val currency = state.currency
        val inCurrency = if (currency.isBlank()) "" else " ($currency)"
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp + LocalBottomBarPadding.current)
        ) {
            item { CurrencyRow(state.currencies, currency, trades::setCurrency, Modifier.padding(horizontal = 16.dp)) }
            if (stats.withoutOrders > 0) {
                item {
                    Note(
                        "${stats.withoutOrders} of ${state.trades.size} trades have no orders cached, so they're left out. " +
                            "Full re-sync, in the Bot screen's menu, fetches them.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            if (stats.count == 0) {
                item { Note("No trade here has its orders cached.", Modifier.padding(16.dp)) }
                return@LazyColumn
            }
            overview(stats)
            item {
                Title("Single entry or added to")
                SideBySide(stats.singleEntry, stats.addedTo, "One entry" to "With adds")
            }
            item {
                Title("Single exit or trimmed")
                SideBySide(stats.singleExit, stats.trimmed, "One exit" to "With trims")
            }
            byEntries(stats)
            stats.capital?.let { capital(it, inCurrency) }
            adds(stats)
            stats.trims?.let { trims(it, inCurrency) }
            byTag(stats, inCurrency)
            byPair(stats, inCurrency, onPairClick)
        }
    }
}

private fun LazyListScope.overview(stats: AddsTrims) = item {
    Title("How often")
    fun share(n: Int) = "$n (${num(n * 100.0 / stats.count)}%)"
    ValueRow("Trades with adds", share(stats.withAdds))
    ValueRow("Trades with trims", share(stats.withTrims))
    ValueRow("Entries / exits per trade", "${num(stats.avgEntries)} / ${num(stats.avgExits)}")
    ValueRow("Most entries", stats.mostEntries.toString())
    stats.atCap?.let { ValueRow("Used every add allowed", share(it)) }
}

/** Performance's table, a row per number of entries. */
private fun LazyListScope.byEntries(stats: AddsTrims) = item {
    Title("By number of entries")
    val rows = stats.byEntries.map { row ->
        StatsRow(
            label = if (row.orMore) "${row.entries}+" else row.entries.toString(),
            profitPct = row.stats.avgProfitPct ?: 0.0,
            profitAbs = row.stats.profit,
            count = row.stats.count
        )
    }
    val scale = StatsScale(rows)
    StatsRowItem(label = "Entries", profitPct = "Avg %", profitAbs = "Profit", count = "Count", isHeader = true)
    HorizontalDivider()
    rows.zip(stats.byEntries).forEach { (row, entries) ->
        StatsRowItem(
            label = row.label + if (entries.atCap > 0) " · ${entries.atCap} at limit" else "",
            profitPct = num(row.profitPct),
            profitAbs = money(row.profitAbs),
            count = row.count.toString(),
            profitColor = tone(row.profitAbs),
            pctColor = tone(row.profitPct),
            bar = scale.barOf(row)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    val atCap = stats.trades.filter { it.atCap }
    if (atCap.isNotEmpty()) {
        val win = atCap.count { it.trade.profitRatio >= 0.0 } * 100.0 / atCap.size
        Note(
            "The ${atCap.size} that used every add: ${num(win)}% won, ${money(atCap.sumOf { it.trade.profitAbs })} in all.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

private fun LazyListScope.capital(capital: Capital, inCurrency: String) = item {
    Title("Capital of the trades with adds$inCurrency")
    ValueRow("First entry's stake, avg", money(capital.avgInitialStake))
    ValueRow("Most stake held, avg", money(capital.avgPeakStake))
    ValueRow("Most stake held, one trade", money(capital.maxPeakStake))
    ValueRow("Stake growth, avg", "×${num(capital.avgGrowth)}")
    ValueRow("Stake growth, most", "×${num(capital.maxGrowth)}")
    ValueRow("Profit on all the stake, avg", fmtSignedPct(capital.avgProfitPct.roundTo2() + 0.0), tone(capital.avgProfitPct))
    ValueRow("Profit on the first stake, avg", fmtSignedPct(capital.avgProfitOnInitialPct.roundTo2() + 0.0), tone(capital.avgProfitOnInitialPct))
    Note(
        "FreqTrade's profit % is on all the stake a trade put in. On the first entry's stake, it's what the trade " +
            "returned on what it started with. Stake growth is the most it held over its first entry.",
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

private fun LazyListScope.adds(stats: AddsTrims) {
    if (stats.adds.isEmpty()) return
    item {
        Title("When the adds filled")
        TableRow(AnnotatedString("Add"), listOf("Trades", "Against entry", "After open"), isHeader = true)
        HorizontalDivider()
    }
    items(stats.adds, key = { "add${it.index}" }) { add ->
        TableRow(
            AnnotatedString("#${add.index}"),
            listOf(add.count.toString(), "${num(add.avgMovePct)}%", add.avgDelayMs?.let(::formatDuration) ?: NONE)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    item {
        stats.avgBasisImprovementPct?.let { ValueRow("Average entry better than the first by", "${num(it)}%", tone(it)) }
        stats.avgFirstAddDelayMs?.let { ValueRow("First add after, avg", formatDuration(it)) }
        stats.avgBetweenAddsMs?.let { ValueRow("Between adds, avg", formatDuration(it)) }
        Note(
            "Against entry: how far the price had gone against the trade since its first entry, on average.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

private fun LazyListScope.trims(trims: Trims, inCurrency: String) = item {
    Title("Trims$inCurrency")
    ValueRow("Made by the trims", money(trims.trimProfit), tone(trims.trimProfit))
    ValueRow("Made by the last exits", money(trims.finalProfit), tone(trims.finalProfit))
    ValueRow("Position trimmed, avg", "${num(trims.avgTrimmedPct)}%")
    ValueRow("Trimmed in profit, closed at a loss", trims.trimmedThenLost.toString())
    trims.avgAfterTrimPct?.let { ValueRow("Last exit against the trims, avg", fmtSignedPct(it.roundTo2() + 0.0), tone(it)) }
    Note(
        "Before fees. The last exit against the trims: above zero, what was kept went on in the trade's favour.",
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

private fun LazyListScope.byTag(stats: AddsTrims, inCurrency: String) {
    if (stats.byTag.isEmpty()) return
    item {
        Title("By order tag$inCurrency")
        TableRow(AnnotatedString("Tag"), listOf("Trades", "Win rate", "Profit"), isHeader = true)
        HorizontalDivider()
    }
    items(stats.byTag, key = { "tag${it.isAdd}${it.tag}" }) { row ->
        TableRow(
            AnnotatedString((if (row.isAdd) "Add · " else "Trim · ") + row.tag),
            listOf(row.trades.toString(), "${num(row.wins * 100.0 / row.trades)}%", money(row.profit)),
            colors = listOf(null, null, tone(row.profit))
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun LazyListScope.byPair(stats: AddsTrims, inCurrency: String, onPairClick: (String) -> Unit) {
    item {
        Title("By pair$inCurrency")
        TableRow(AnnotatedString("Pair"), listOf("Added to", "Entries", "With adds", "Without"), isHeader = true)
        HorizontalDivider()
    }
    items(stats.byPair, key = { "pair${it.pair}" }) { row ->
        TableRow(
            pairAnnotated(row.pair, pairQuoteColor()),
            listOf(
                "${row.withAdds} / ${row.trades}",
                num(row.avgEntries),
                row.profitWithAdds?.let(::num) ?: NONE,
                row.profitWithout?.let(::num) ?: NONE
            ),
            colors = listOf(null, null, row.profitWithAdds?.let(::signColor), row.profitWithout?.let(::signColor)),
            onClick = { onPairClick(row.pair) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    item {
        Note(
            "Entries: per trade, on average. Then the profit of the trades with adds, and of those without.",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/** Two decimals, and 0.00 for what rounds to zero from below (not -0.00). */
private fun num(value: Double): String = fmt2(value.roundTo2() + 0.0)

/** [num] for a money amount: "••••" in privacy mode. */
private fun money(value: Double): String = maskAmount(num(value))

/** [signColor] of what's shown: a -0.004 written as 0.00 isn't red. */
private fun tone(value: Double): Color = signColor(value.roundTo2())

/** A figure on a line of its own: what it is, then its value. */
@Composable
private fun ValueRow(label: String, value: String, color: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = color ?: MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** A label and a value per column, as [SideRow] with more columns. */
@Composable
private fun TableRow(
    label: AnnotatedString,
    values: List<String>,
    isHeader: Boolean = false,
    colors: List<Color?> = emptyList(),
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
        Text(label, style = style, fontWeight = weight, color = plain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
        values.forEachIndexed { i, value ->
            Text(
                value,
                style = style,
                fontWeight = weight,
                color = colors.getOrNull(i) ?: plain,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** The grid's card: the share with adds and trims, and profit by number of entries. */
@Composable
internal fun AddsTrimsPreview(stats: AddsTrims, modifier: Modifier) {
    Column(modifier) {
        Note(
            "${num(stats.withAdds * 100.0 / stats.count)}% with adds · ${num(stats.withTrims * 100.0 / stats.count)}% with trims",
            Modifier.padding(bottom = 4.dp)
        )
        val rows = stats.byEntries.map { row ->
            StatsRow(
                label = (if (row.orMore) "${row.entries}+" else row.entries.toString()) + if (row.entries == 1 && !row.orMore) " entry" else " entries",
                profitPct = row.stats.avgProfitPct ?: 0.0,
                profitAbs = row.stats.profit,
                count = row.stats.count
            )
        }
        val scale = StatsScale(rows)
        rows.take(PREVIEW_ROWS).forEach { row ->
            StatsRowItem(
                label = row.label,
                profitPct = num(row.profitPct),
                profitAbs = money(row.profitAbs),
                count = row.count.toString(),
                profitColor = tone(row.profitAbs),
                pctColor = tone(row.profitPct),
                bar = scale.barOf(row)
            )
        }
    }
}

/** As many rows as fit the card's 200 dp. */
private const val PREVIEW_ROWS = 4
