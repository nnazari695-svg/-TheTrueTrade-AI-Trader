package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.codeskraps.chartlib.model.ChartStyle

private fun ChartStyle.displayName(): String = when (this) {
    ChartStyle.Candles -> "Candles"
    ChartStyle.HollowCandles -> "Hollow candles"
    ChartStyle.HeikinAshi -> "Heikin-Ashi"
    ChartStyle.Bars -> "Bars"
    ChartStyle.Line -> "Line"
    ChartStyle.Area -> "Area"
}

/**
 * How the chart draws prices, opened from the chart's "Chart type" toolbar button: one row per
 * [ChartStyle] ([current] ticked) and a log price scale switch. Both are kept for every chart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartStyleSheet(
    current: ChartStyle,
    onPick: (ChartStyle) -> Unit,
    logScale: Boolean,
    onLogScaleChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = "Chart type",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
            ChartStyle.entries.forEach { style ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(style); onDismiss() }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(style.displayName(), modifier = Modifier.weight(1f))
                    if (style == current) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = logScale, role = Role.Switch, onValueChange = onLogScaleChange)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Log price scale")
                    Text(
                        "Equal percentage moves take equal heights. Double-tap the price axis to fit it again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = logScale, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
