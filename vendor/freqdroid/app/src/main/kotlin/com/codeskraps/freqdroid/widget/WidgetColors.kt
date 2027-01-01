package com.codeskraps.freqdroid.widget

import androidx.compose.runtime.Immutable
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.codeskraps.freqdroid.feature.common.widget.DayNightColor
import com.codeskraps.freqdroid.feature.common.widget.WidgetPalette

/** [WidgetPalette] for Glance: the launcher picks day or night. */
@Immutable
internal class WidgetColors(palette: WidgetPalette) {
    val background = palette.background.provider()
    val text = palette.text.provider()
    val muted = palette.muted.provider()
    val divider = palette.divider.provider()
    val profit = palette.profit.provider()
    val loss = palette.loss.provider()
    val line = palette.line.provider()

    fun of(amount: Double): ColorProvider = when {
        amount > 0 -> profit
        amount < 0 -> loss
        else -> text
    }
}

private fun DayNightColor.provider(): ColorProvider = ColorProvider(day = day, night = night)
