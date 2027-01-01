package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.compose.foundation.layout.PaddingValues
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.StatsRowItem
import com.codeskraps.freqdroid.feature.common.ui.StatsScale
import com.codeskraps.freqdroid.feature.common.ui.WalletHistoryChart
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.ui.signColor
import com.codeskraps.freqdroid.feature.common.util.formatDuration

/** The sides' lines. Not green and red, which are profit and loss; blue and orange are told apart by everyone. */
private val ColorLong = Color(0xFF3D8BFF)
private val ColorShort = Color(0xFFF59E0B)

internal const val NONE = "–"

/**
 * Stats → Long / Short: the closed longs against the closed shorts, added up, over time, side by
 * side, and pair by pair. Only there when a bot in view can short ([CanShortViewModel]).
 */
@Composable
internal fun LongShortPage(viewModel: ClosedTradesViewModel) {
    val state by viewModel.state.collectAsState()
    WithClosedTrades(state) {
        val sides = remember(state.trades) { longShort(state.trades) }
        val currency = state.currency
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp + LocalBottomBarPadding.current)
        ) {
            item { CurrencyRow(state.currencies, currency, viewModel::setCurrency, Modifier.padding(horizontal = 16.dp)) }
            item { SideTotals(sides, currency) }
            item {
                Title("Cumulative profit")
                LongShortChart(sides, currency, Modifier.fillMaxWidth().height(220.dp).padding(horizontal = 16.dp))
            }
            item {
                Title("Side by side")
                SideBySide(sides.long, sides.short)
            }
            item {
                Title("By pair")
                SideRow(AnnotatedString("Pair"), "Long", "Short", isHeader = true)
                HorizontalDivider()
            }
            items(sides.pairs, key = { it.pair }) { row ->
                SideRow(
                    pairAnnotated(row.pair, pairQuoteColor()),
                    row.long?.let(::fmt2) ?: NONE,
                    row.short?.let(::fmt2) ?: NONE,
                    longColor = row.long?.let(::signColor),
                    shortColor = row.short?.let(::signColor)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
internal fun Title(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.Medium,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
)

/** Performance's table with a row per side. */
@Composable
private fun SideTotals(sides: LongShort, currency: String) {
    val rows = listOf("Long" to sides.long, "Short" to sides.short).map { (label, side) ->
        StatsRow(label = label, profitPct = side.avgProfitPct ?: 0.0, profitAbs = side.profit, count = side.count)
    }
    val scale = StatsScale(rows)
    StatsRowItem(label = "Side", profitPct = "Avg %", profitAbs = "Profit", count = "Count", isHeader = true)
    HorizontalDivider()
    rows.forEach { row ->
        StatsRowItem(
            label = row.label,
            profitPct = if (row.count > 0) fmt2(row.profitPct) else NONE,
            profitAbs = fmtAmount2(row.profitAbs),
            count = row.count.toString(),
            profitColor = signColor(row.profitAbs),
            pctColor = if (row.count > 0) signColor(row.profitPct) else MaterialTheme.colorScheme.onSurfaceVariant,
            bar = scale.barOf(row)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    val total = rows.sumOf { it.profitAbs }
    StatsRowItem(
        label = if (currency.isBlank()) "Total" else "Total ($currency)",
        profitPct = "",
        profitAbs = fmtAmount2(total),
        count = rows.sumOf { it.count }.toString(),
        profitColor = signColor(total),
        fontWeight = FontWeight.Medium
    )
}

/** Each side's profit added up over time; a side without trades has no line. */
@Composable
internal fun LongShortChart(sides: LongShort, currency: String, modifier: Modifier) {
    val series = remember(sides) {
        listOf(WalletSeries("Long", ColorLong, sides.longLine), WalletSeries("Short", ColorShort, sides.shortLine))
    }
    WalletHistoryChart(series = series, captureStartMs = null, stakeCurrency = currency, zeroLine = true, modifier = modifier)
}

/** Two sets of trades' figures in two columns, named [columns]: Long / Short's, or Adds / trims' with and without. */
@Composable
internal fun SideBySide(long: SideStats, short: SideStats, columns: Pair<String, String> = "Long" to "Short") {
    SideRow(AnnotatedString(""), columns.first, columns.second, isHeader = true)
    HorizontalDivider()
    @Composable
    fun row(label: String, value: (SideStats) -> Double?, format: (Double) -> String) {
        SideRow(AnnotatedString(label), value(long)?.let(format) ?: NONE, value(short)?.let(format) ?: NONE)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    // The amount under the percentage: side by side they don't fit a phone's half column.
    @Composable
    fun tradeRow(label: String, value: (SideStats) -> Trade?) {
        fun text(t: Trade?) =
            t?.let { "${fmtSignedPct(it.profitRatio * 100)}\n${fmtMoney(it.profitAbs, quoteCurrency(it.pair))}" } ?: NONE
        SideRow(
            AnnotatedString(label),
            text(value(long)),
            text(value(short)),
            longColor = value(long)?.let { signColor(it.profitAbs) },
            shortColor = value(short)?.let { signColor(it.profitAbs) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    SideRow(AnnotatedString("Won / lost"), long.wonLost, short.wonLost)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    row("Win rate", value = { it.winRatePct }) { "${fmt2(it)}%" }
    row("Profit factor", value = { it.profitFactor }, format = ::fmt2)
    row("Avg time held", value = { it.avgHeldMs?.toDouble() }) { formatDuration(it.toLong()) }
    tradeRow("Best trade") { it.best }
    tradeRow("Worst trade") { it.worst }
}

private val SideStats.wonLost: String get() = if (count == 0) NONE else "$wins / ${count - wins}"

/** A label and a value per side, as Performance's rows are. */
@Composable
internal fun SideRow(
    label: AnnotatedString,
    long: String,
    short: String,
    isHeader: Boolean = false,
    longColor: Color? = null,
    shortColor: Color? = null
) {
    val style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    val plain = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = style, fontWeight = weight, color = plain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
        Text(long, style = style, fontWeight = weight, color = longColor ?: plain, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(short, style = style, fontWeight = weight, color = shortColor ?: plain, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}
