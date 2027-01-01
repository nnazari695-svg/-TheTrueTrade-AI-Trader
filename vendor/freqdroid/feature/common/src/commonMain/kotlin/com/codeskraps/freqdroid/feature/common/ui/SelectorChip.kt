package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The app's one-of-many selector: a chip with a thin outline, tinted with the primary colour when
 * selected. Every chip row uses it (Stats' and the Bot screen's tabs, the bot rows on Pairs and
 * Stats, periods, chart pickers, the trade form), so they all look the same. Set [fillWidth] when
 * [modifier] gives the chip its width (a weight in a row), so the label centres in it.
 */
@Composable
fun SelectorChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fillWidth: Boolean = false
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        label = {
            Text(
                text = text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
            )
        },
        // The label is centred, so it needs none of the sides' padding: short ones ("ALL") still fit
        // when the row is narrow.
        contentPadding = if (fillWidth) PaddingValues(0.dp) else FilterChipDefaults.ContentPadding,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
            selectedLabelColor = MaterialTheme.colorScheme.primary,
            containerColor = Color.Transparent,
            labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    )
}
