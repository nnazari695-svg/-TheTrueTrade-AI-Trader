package com.codeskraps.freqdroid.feature.common.sort

import com.codeskraps.freqdroid.feature.common.navigation.SheetAction
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.SearchField
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip

/** The rows above the lists are short: a button as tall as its text, not a 48 dp tap row. */
private val CompactButtonPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
private val CompactRowHeight = 28.dp

@Composable
private fun CompactTextButton(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = CompactButtonPadding,
        modifier = Modifier.height(CompactRowHeight),
    ) {
        // labelMedium, not the button's labelLarge: as small as the "N of M" beside it.
        ProvideTextStyle(MaterialTheme.typography.labelMedium) { content() }
    }
}

private fun ListSort<*>.arrow(): ImageVector =
    if (descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward

/** "Profit % ↓": the field and its direction, as the controls show it. */
@Composable
private fun SortLabel(sort: ListSort<*>) {
    Text((sort.field as SortField).label)
    Spacer(Modifier.width(2.dp))
    Icon(sort.arrow(), contentDescription = if (sort.descending) "descending" else "ascending", modifier = Modifier.size(14.dp))
}

/**
 * A list's sort, on the right above it: the field and its direction, opening a menu of
 * [fields]. The current field again flips the direction. Positions and Open Orders.
 */
@Composable
fun <F> SortRow(sort: ListSort<F>, fields: List<F>, onChange: (ListSort<F>) -> Unit, modifier: Modifier = Modifier)
    where F : Enum<F>, F : SortField {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.End
    ) {
        Box {
            CompactTextButton(onClick = { open = true }) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                SortLabel(sort)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                fields.forEach { field ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                field.label,
                                fontWeight = if (field == sort.field) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (field == sort.field) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = if (field == sort.field) {
                            { Icon(sort.arrow(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) }
                        } else null,
                        onClick = {
                            onChange(sort.pick(field))
                            open = false
                        }
                    )
                }
            }
        }
    }
}

/**
 * Above Fills and Closed Trades: how many show when a filter is on (with Clear), and the button
 * that opens their sort-and-filter sheet, showing the current sort.
 */
@Composable
fun SortFilterBar(
    sort: ListSort<*>,
    filterActive: Boolean,
    shown: Int,
    total: Int,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (filterActive) {
            Text(
                "$shown of $total",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            CompactTextButton(onClick = onClear) { Text("Clear") }
        }
        Spacer(Modifier.weight(1f))
        CompactTextButton(onClick = onOpen) {
            Icon(
                Icons.Default.FilterList,
                contentDescription = "Sort and filter",
                tint = if (filterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            SortLabel(sort)
        }
    }
}

@Composable
private fun SheetSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)
    )
}

/** The sort fields as rows: the current one in the accent colour with its direction. */
@Composable
private fun <F> SortRows(sort: ListSort<F>, fields: List<F>, onChange: (ListSort<F>) -> Unit)
    where F : Enum<F>, F : SortField {
    fields.forEach { field ->
        val current = field == sort.field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onChange(sort.pick(field)) }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                field.label,
                modifier = Modifier.weight(1f),
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
            )
            if (current) {
                Text(
                    sortDirectionLabel(field, sort.descending),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                Icon(sort.arrow(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** "Newest first", "Largest first", "A to Z": what the direction means for [field]. */
fun sortDirectionLabel(field: SortField, descending: Boolean): String = when (field.label) {
    "Pair" -> if (descending) "Z to A" else "A to Z"
    "Opened", "Closed", "Placed", "Time" -> if (descending) "Newest first" else "Oldest first"
    "Duration" -> if (descending) "Longest first" else "Shortest first"
    "Closest to fill" -> if (descending) "Farthest first" else "Closest first"
    else -> if (descending) "Highest first" else "Lowest first"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipChoice(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            SelectorChip(text = label(option), selected = option == selected, onClick = { onSelect(option) })
        }
    }
}

@Composable
private fun SortFilterSheet(onDismiss: () -> Unit, onReset: () -> Unit, content: @Composable () -> Unit) {
    PlatformSheet("Sort and filter", onDismiss, action = SheetAction("Reset", onClick = onReset)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) { content() }
    }
}

/** Fills: sort by time, value or pair; filter by pair and entries or exits. */
@Composable
fun FillsSortFilterSheet(
    sort: ListSort<FillSortField>,
    filter: FillFilter,
    onSortChange: (ListSort<FillSortField>) -> Unit,
    onFilterChange: (FillFilter) -> Unit,
    onDismiss: () -> Unit
) {
    // The field's own text: a key press would be lost on the way through the ViewModel and back.
    var pair by remember { mutableStateOf(filter.pair) }
    SortFilterSheet(
        onDismiss = onDismiss,
        onReset = { pair = ""; onSortChange(DefaultSorts.fills); onFilterChange(FillFilter()) }
    ) {
        SheetSection("Sort by")
        SortRows(sort, FillSortField.entries, onSortChange)
        HorizontalDivider(Modifier.padding(top = 8.dp))
        SheetSection("Pair")
        SearchField(query = pair, onQueryChange = { pair = it; onFilterChange(filter.copy(pair = it)) }, placeholder = "Any pair")
        SheetSection("Side")
        ChipChoice(FillSide.entries, filter.side, { it.label }) { onFilterChange(filter.copy(side = it)) }
    }
}

/**
 * Closed Trades: sort by close or open time, profit, duration or pair; filter by pair, wins or
 * losses, long or short (when any trade is short), exit reason and entry tag (when there's more
 * than one).
 */
@Composable
fun ClosedTradesSortFilterSheet(
    sort: ListSort<ClosedSortField>,
    filter: ClosedTradeFilter,
    exitReasons: List<String>,
    enterTags: List<String>,
    hasShorts: Boolean,
    onSortChange: (ListSort<ClosedSortField>) -> Unit,
    onFilterChange: (ClosedTradeFilter) -> Unit,
    onDismiss: () -> Unit
) {
    // The field's own text: a key press would be lost on the way through the ViewModel and back.
    var pair by remember { mutableStateOf(filter.pair) }
    SortFilterSheet(
        onDismiss = onDismiss,
        onReset = { pair = ""; onSortChange(DefaultSorts.closed); onFilterChange(ClosedTradeFilter()) }
    ) {
        SheetSection("Sort by")
        SortRows(sort, ClosedSortField.entries, onSortChange)
        HorizontalDivider(Modifier.padding(top = 8.dp))
        SheetSection("Pair")
        SearchField(query = pair, onQueryChange = { pair = it; onFilterChange(filter.copy(pair = it)) }, placeholder = "Any pair")
        SheetSection("Result")
        ChipChoice(TradeOutcome.entries, filter.outcome, { it.label }) { onFilterChange(filter.copy(outcome = it)) }
        if (hasShorts || filter.direction != TradeDirection.ALL) {
            SheetSection("Direction")
            ChipChoice(TradeDirection.entries, filter.direction, { it.label }) { onFilterChange(filter.copy(direction = it)) }
        }
        if (exitReasons.size > 1 || filter.exitReason != null) {
            SheetSection("Exit reason")
            ChipChoice(listOf<String?>(null) + exitReasons, filter.exitReason, { it ?: "Any" }) {
                onFilterChange(filter.copy(exitReason = it))
            }
        }
        if (enterTags.size > 1 || filter.enterTag != null) {
            SheetSection("Entry tag")
            ChipChoice(listOf<String?>(null) + enterTags, filter.enterTag, { it ?: "Any" }) {
                onFilterChange(filter.copy(enterTag = it))
            }
        }
    }
}
