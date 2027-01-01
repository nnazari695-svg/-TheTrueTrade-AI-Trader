package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** How long a manual lock lasts. */
enum class LockDuration(val label: String, val ms: Long) {
    MIN_30("30 min", 30 * 60_000L),
    HOUR_1("1 h", 60 * 60_000L),
    HOUR_4("4 h", 4 * 60 * 60_000L),
    HOUR_12("12 h", 12 * 60 * 60_000L),
    DAY_1("24 h", 24 * 60 * 60_000L),
    DAY_7("7 days", 7 * 24 * 60 * 60_000L)
}

/** Which side a lock blocks; FreqTrade's `side` values. */
enum class LockSide(val label: String, val apiValue: String) {
    BOTH("Both", "*"),
    LONG("Long", "long"),
    SHORT("Short", "short")
}

/** [whitelist] pairs matching [query] (case ignored), at most [limit]; the first ones for a blank query. */
fun lockPairSuggestions(whitelist: List<String>, query: String, limit: Int = 8): List<String> {
    val q = query.trim()
    if (q.isEmpty()) return whitelist.take(limit)
    return whitelist.filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }.take(limit)
}

/**
 * Locks a pair on the bot (`POST /locks`): the pair (typed, or picked from [whitelist]), how long,
 * which side (only when [canShort]) and an optional reason. FreqTrade won't open a trade on a
 * locked pair; open trades on it are unaffected.
 */
@Composable
fun LockPairSheet(
    whitelist: List<String>,
    canShort: Boolean,
    isLoading: Boolean,
    onConfirm: (pair: String, side: LockSide, duration: LockDuration, reason: String) -> Unit,
    onDismiss: () -> Unit,
    initialPair: String = ""
) {
    var pair by remember { mutableStateOf(initialPair) }
    var duration by remember { mutableStateOf(LockDuration.HOUR_1) }
    var side by remember { mutableStateOf(LockSide.BOTH) }
    var reason by remember { mutableStateOf("") }

    ActionSheet(
        title = "Lock pair",
        message = "The bot opens no new trade on the pair until the lock ends. Open trades carry on.",
        onDismiss = onDismiss,
        isLoading = isLoading
    ) {
        OutlinedTextField(
            value = pair,
            onValueChange = { pair = it },
            label = { Text("Pair (e.g. BTC/USDT)") },
            singleLine = true,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth()
        )
        val suggestions = lockPairSuggestions(whitelist, pair)
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                suggestions.forEach { s ->
                    SelectorChip(text = s, selected = false, onClick = { pair = s }, enabled = !isLoading)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        SheetLabel("For")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LockDuration.entries.forEach { d ->
                SelectorChip(text = d.label, selected = d == duration, onClick = { duration = d }, enabled = !isLoading)
            }
        }

        if (canShort) {
            Spacer(Modifier.height(12.dp))
            SheetLabel("Side")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LockSide.entries.forEach { s ->
                    SelectorChip(text = s.label, selected = s == side, onClick = { side = s }, enabled = !isLoading)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            label = { Text("Reason (optional)") },
            singleLine = true,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        SheetButton(
            text = "Lock",
            onClick = { onConfirm(pair.trim().uppercase(), if (canShort) side else LockSide.BOTH, duration, reason) },
            isLoading = isLoading,
            enabled = pair.isNotBlank()
        )
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(4.dp))
}
