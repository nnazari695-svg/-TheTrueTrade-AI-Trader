package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import com.codeskraps.freqdroid.feature.common.navigation.SheetSize
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip

/** More pairs than this get a search. */
private const val PAIRS_WITHOUT_SEARCH = 8

/** "1h" of the chart's own pair, "BTC/USDT 1h" of another. */
internal val ChartCandles.name: String
    get() = when {
        isOwnPair -> timeframe
        pair.isEmpty() -> "$timeframe, another pair"
        else -> "$pair $timeframe"
    }

private fun ChartState.ownName() = listOf(ownTimeframe, "strategy").filter { it.isNotEmpty() }.joinToString(" · ")

/** More candles than this, as a bot with several pairs or a backtest's server has, are in the sheet instead. */
private const val MENU_ITEMS = 12

/** The timeframe in a chart's own bar, with the others behind it. The first chart's also has the second one. */
@Composable
internal fun CandlesPicker(state: ChartState, sheets: ChartSheets, onPick: (ChartCandles?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Another timeframe", role = Role.DropdownList) {
                    if (state.others.size > MENU_ITEMS) sheets.candles = true else open = true
                }
                .heightIn(min = 40.dp).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(state.candlesName, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 480.dp)) {
            (listOf(null) + state.others).forEach { candles ->
                DropdownMenuItem(
                    text = { Text(candles?.name ?: state.ownName()) },
                    trailingIcon = if (candles == state.other) {
                        { Icon(Icons.Default.Check, contentDescription = "Shown", tint = MaterialTheme.colorScheme.primary) }
                    } else null,
                    onClick = {
                        open = false
                        onPick(candles)
                    }
                )
            }
            if (sheets.second.room.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                (listOf(SecondChart.NONE) + sheets.second.room).forEach { place ->
                    DropdownMenuItem(
                        text = { Text(place.label) },
                        trailingIcon = if (place == sheets.second.shown) {
                            { Icon(Icons.Default.Check, contentDescription = "Shown", tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        onClick = {
                            open = false
                            sheets.second.pick(place)
                        }
                    )
                }
            }
        }
    }
}

/**
 * The same in a sheet, a pair a row: what the strategy uses first, then the bot's other pairs, or
 * the rest of what a backtest's server has, which can be hundreds.
 */
@Composable
internal fun CandlesSheet(state: ChartState, onPick: (ChartCandles?) -> Unit, second: SecondChartChoice, onDismiss: () -> Unit) {
    val (own, others) = remember(state.others) { state.others.partition { it.isOwnPair } }
    val pairs = remember(others) { others.groupBy { it.pair }.toList() }
    // At half its height a phone's keyboard would cover the search.
    PlatformSheet("Timeframe", onDismiss = onDismiss, size = if (pairs.size > PAIRS_WITHOUT_SEARCH) SheetSize.Full else SheetSize.Half) {
        var search by rememberSaveable { mutableStateOf("") }
        val found = pairs.filter { it.first.contains(search.trim(), ignoreCase = true) }
        fun pick(candles: ChartCandles?) {
            onDismiss()
            onPick(candles)
        }
        LazyColumn(
            Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp + LocalBottomBarPadding.current)
        ) {
            item(key = "own") {
                PairRow(state.pair) {
                    SelectorChip(state.ownName(), state.other == null, { pick(null) })
                    own.forEach { SelectorChip(it.timeframe, it == state.other, { pick(it) }) }
                }
            }
            if (second.room.isNotEmpty()) item(key = "second") {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PairRow("Charts") {
                    (listOf(SecondChart.NONE) + second.room).forEach { place ->
                        SelectorChip(place.label, place == second.shown, {
                            onDismiss()
                            second.pick(place)
                        })
                    }
                }
            }
            if (pairs.size > PAIRS_WITHOUT_SEARCH) item(key = "search") {
                OutlinedTextField(
                    search, { search = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text("Search pairs") }, singleLine = true
                )
            }
            items(found, key = { "pair " + it.first }) { (pair, candles) ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PairRow(pair.ifEmpty { "Another pair" }, note = if (candles.any { it.isStrategys }) "The strategy uses it" else null) {
                    candles.forEach { SelectorChip(it.timeframe, it == state.other, { pick(it) }) }
                }
            }
            if (found.isEmpty() && pairs.isNotEmpty()) item(key = "none") {
                Text("No pairs found", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PairRow(pair: String, note: String? = null, chips: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(pair, style = MaterialTheme.typography.titleSmall)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}
