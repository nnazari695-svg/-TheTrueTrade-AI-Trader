package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.feature.common.navigation.SheetSize
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.SearchField
import com.codeskraps.freqdroid.feature.common.ui.SheetButton
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.utcDateParts

@Composable
internal fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), colors = freqCardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
internal fun SideBySide(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** A read-only field that opens [onClick]'s sheet. */
@Composable
internal fun TapField(label: String, shown: String, modifier: Modifier, error: String? = null, note: String? = null, onClick: () -> Unit) {
    val under = error ?: note
    Box(modifier) {
        OutlinedTextField(
            value = shown, onValueChange = {}, readOnly = true, singleLine = true, isError = error != null,
            label = { Text(label, maxLines = 1) },
            supportingText = under?.let { { Text(it) } },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            // The box over it speaks for it.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}
        )
        // Over the field: a read-only text field keeps its taps to itself.
        Box(
            Modifier.matchParentSize().clickable(role = Role.DropdownList, onClickLabel = "Choose", onClick = onClick)
                .semantics { contentDescription = listOfNotNull(label, shown.ifBlank { null }, under).joinToString(", ") }
        )
    }
}

@Composable
internal fun ChoiceSheet(title: String, options: List<Pair<String, String>>, selected: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    if (options.size <= 8) {
        PlatformSheet(title, onDismiss) {
            Column(Modifier.padding(bottom = 24.dp)) {
                options.forEach { (value, text) -> ChoiceRow(text, value == selected) { onPick(value) } }
            }
        }
        return
    }
    // Full height with a search, so it doesn't shrink while the list narrows down.
    PlatformSheet(title, onDismiss, SheetSize.Full) {
        Column(Modifier.fillMaxHeight()) {
            SearchField(query, { query = it }, "Search")
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalBottomBarPadding.current)) {
                items(options.filter { it.second.contains(query.trim(), ignoreCase = true) }, key = { it.first }) { (value, text) ->
                    ChoiceRow(text, value == selected) { onPick(value) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, Modifier.weight(1f))
        if (selected) Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
    }
}

/** A UTC day, as FreqTrade counts them; [none] when there's none, null when there has to be one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(label: String, ms: Long?, none: String?, modifier: Modifier, onPick: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = ms?.let { utcDateParts(it) }?.let { "${MONTHS[it.month - 1]} ${it.day}, ${it.year}" }
    TapField(label, shown ?: none.orEmpty(), modifier) { open = true }
    if (!open) return
    // Its dates are UTC midnights. Outside the sheet, which iOS builds again after App lock.
    val picker = rememberDatePickerState(initialSelectedDateMillis = ms)
    PlatformSheet(label, onDismiss = { open = false }) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            DatePicker(picker, colors = DatePickerDefaults.colors(containerColor = Color.Transparent), title = null)
            SheetButton(text = "Use this date", enabled = picker.selectedDateMillis != null, onClick = {
                open = false
                onPick(picker.selectedDateMillis)
            })
            if (none != null) TextButton(onClick = {
                open = false
                onPick(null)
            }) { Text(none) }
        }
    }
}
