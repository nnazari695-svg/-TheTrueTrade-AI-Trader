package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.TradeDirection

@Composable
fun SummaryLine(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = valueColor
        )
    }
}

/** All, Long or Short: chips sharing the width, as the other Stats pages' selectors. */
@Composable
fun DirectionFilterRow(
    selected: TradeDirection,
    onSelect: (TradeDirection) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TradeDirection.entries.forEach { dir ->
            SelectorChip(
                text = when (dir) {
                    TradeDirection.ALL -> "All"
                    TradeDirection.LONG -> "Long"
                    TradeDirection.SHORT -> "Short"
                },
                selected = selected == dir,
                onClick = { onSelect(dir) },
                modifier = Modifier.weight(1f),
                fillWidth = true
            )
        }
    }
}

@Composable
fun MetricRow(
    metric: String,
    value: String,
    isHeader: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = metric,
            style = if (isHeader) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.bodySmall,
            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = if (isHeader) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.bodySmall,
            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Medium,
            color = if (isHeader) MaterialTheme.colorScheme.onSurface else valueColor,
            modifier = Modifier.weight(0.55f)
        )
    }
    if (!isHeader) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
