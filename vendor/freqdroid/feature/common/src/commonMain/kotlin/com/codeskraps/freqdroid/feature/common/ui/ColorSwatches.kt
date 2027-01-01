package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.codeskraps.chartlib.util.parseChartColor

/**
 * The colours a bot can take: the indicator palette without white and yellow, which its badge
 * (initials in the colour on a tint of it) can't show on a light background.
 */
val BOT_PALETTE = listOf(
    "#2196F3", "#FF9800", "#4CAF50", "#E91E63", "#9C27B0",
    "#00BCD4", "#F44336", "#8BC34A"
)

/** As the chart reads it: hex, rgb()/rgba() or a CSS name; null when it isn't a colour. */
fun parseColorOrNull(hex: String?): Color? = parseChartColor(hex)

/**
 * A scrolling row of colour swatches, the selected one ringed. [selected] leads the row when the
 * palette doesn't have it, so the colour in use is always the ticked one.
 *
 * With [defaultColor], the first swatch is "no colour" (drawn in [defaultColor]), picked as null
 * and ticked while [selected] is null; without it, [onPick] only ever gets palette colours.
 */
@Composable
fun ColorSwatches(
    palette: List<String>,
    selected: String?,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    defaultColor: Color? = null,
) {
    val swatches = if (selected == null || palette.any { it.equals(selected, ignoreCase = true) }) {
        palette
    } else {
        listOf(selected) + palette
    }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (defaultColor != null) {
            Swatch(defaultColor, isSelected = selected == null, description = "Default") { onPick(null) }
        }
        swatches.forEach { hex ->
            Swatch(
                color = parseColorOrNull(hex) ?: Color.Gray,
                isSelected = hex.equals(selected, ignoreCase = true),
                description = hex,
            ) { onPick(hex) }
        }
    }
}

@Composable
private fun Swatch(color: Color, isSelected: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = description; this.selected = isSelected },
    )
}

/** A bot's colour (Add/Edit Bot), or the theme's primary for one on Default. */
@Composable
fun botColor(hex: String?): Color = parseColorOrNull(hex) ?: MaterialTheme.colorScheme.primary
