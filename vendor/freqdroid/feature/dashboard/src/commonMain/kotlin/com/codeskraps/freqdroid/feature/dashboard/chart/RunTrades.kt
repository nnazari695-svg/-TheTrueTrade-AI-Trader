package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.PairText
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.tradeDuration

/** A pair a backtest traded, for its chart's picker. */
internal data class RunPair(val pair: String, val trades: Int, val profit: Double)

/** The pairs of [trades], the one that made the most first. */
internal fun runPairs(trades: List<Trade>): List<RunPair> = trades.groupBy { it.pair }
    .map { (pair, own) -> RunPair(pair, own.size, own.sumOf { it.profitAbs }) }
    .sortedWith(compareByDescending<RunPair> { it.profit }.thenBy { it.pair })

/** How the trades beside a backtest's chart are ordered. */
internal enum class RunTradesOrder(val label: String) {
    NEWEST("Newest"), BEST("Best"), WORST("Worst");

    /** The places in [trades] (the first one first), in this order. */
    fun of(trades: List<Trade>): List<Int> = when (this) {
        NEWEST -> trades.indices.toList().asReversed()
        BEST -> trades.indices.sortedByDescending { trades[it].profitRatio }
        WORST -> trades.indices.sortedBy { trades[it].profitRatio }
    }
}

/**
 * The trades of the pair a backtest's chart shows, each opening the chart on it, with the pair
 * itself on top, to go to another of [pairs].
 */
@Composable
internal fun RunTradesList(
    pair: String,
    pairs: List<RunPair>,
    run: RunPosition,
    order: RunTradesOrder,
    onOrder: (RunTradesOrder) -> Unit,
    onPair: (String) -> Unit,
    onTrade: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp
) {
    val shown = remember(run.trades, order) { order.of(run.trades) }
    val listState = rememberLazyListState()
    // The arrows move through the trades too: theirs is kept in view. Another order starts at its top.
    LaunchedEffect(run.current, run.trades) {
        val at = shown.indexOf(run.current).takeIf { it >= 0 } ?: return@LaunchedEffect
        val layout = listState.layoutInfo
        val inView = layout.visibleItemsInfo.any {
            it.index == at && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
        }
        if (!inView) listState.animateScrollToItem((at - 1).coerceAtLeast(0))
    }
    Column(modifier) {
        PairPicker(pair, pairs, onPair)
        Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            RunTradesOrder.entries.forEach { SelectorChip(it.label, it == order, {
                onOrder(it)
                listState.requestScrollToItem(0)
            }) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), listState, PaddingValues(bottom = bottomPadding)) {
            itemsIndexed(shown, key = { _, index -> run.trades[index].tradeId }) { _, index ->
                TradeRow(run.trades[index], isShown = index == run.current, onClick = { onTrade(index) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun PairPicker(pair: String, pairs: List<RunPair>, onPair: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val several = pairs.size > 1
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(enabled = several, onClickLabel = "Another pair", role = Role.DropdownList) { open = true }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PairText(pair, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
            if (several) Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(240.dp).heightIn(max = 480.dp)) {
            pairs.forEach { row ->
                DropdownMenuItem(
                    text = {
                        Column {
                            PairText(row.pair)
                            Text(
                                if (row.trades == 1) "1 trade" else "${row.trades} trades",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = {
                        Text(
                            fmtSignedMoney(row.profit, quoteCurrency(row.pair)),
                            style = MaterialTheme.typography.bodySmall, color = gainColor(row.profit)
                        )
                    },
                    onClick = {
                        open = false
                        onPair(row.pair)
                    },
                    modifier = if (row.pair == pair) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
                )
            }
        }
    }
}

/** When it opened and what it made; under that how long it was held, why it closed and the amount. */
@Composable
private fun TradeRow(trade: Trade, isShown: Boolean, onClick: () -> Unit) {
    val zone = rememberDisplayTimeZone()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth()
            .background(if (isShown) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .semantics { selected = isShown }
            .clickable(onClickLabel = "Show on the chart", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatBotTime(trade.openDate, zone), Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(fmtSignedPct(trade.profitRatio * 100), style = MaterialTheme.typography.bodySmall, color = gainColor(trade.profitRatio))
        }
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull("Short".takeIf { trade.isShort }, tradeDuration(trade.openDate, trade.closeDate), trade.exitReason).joinToString(" · "),
                Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(fmtSignedMoney(trade.profitAbs, quoteCurrency(trade.pair)), style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}

private fun gainColor(value: Double): Color = if (value >= 0.0) ColorProfit else ColorLoss
