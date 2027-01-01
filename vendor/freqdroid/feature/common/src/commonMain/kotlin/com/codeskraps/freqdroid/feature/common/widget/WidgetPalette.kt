package com.codeskraps.freqdroid.feature.common.widget

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.FreqDarkColorScheme
import com.codeskraps.freqdroid.feature.common.theme.FreqLightColorScheme
import com.codeskraps.freqdroid.feature.common.theme.ThemeMode
import com.codeskraps.freqdroid.feature.common.theme.withPrimary

/** One colour on a light home screen and on a dark one. */
@Immutable
data class DayNightColor(val day: Color, val night: Color)

/** The widgets' colours: the app's, following its theme and primary colour settings. */
@Immutable
data class WidgetPalette(
    val background: DayNightColor,
    val text: DayNightColor,
    val muted: DayNightColor,
    val divider: DayNightColor,
    val profit: DayNightColor,
    val loss: DayNightColor,
    val line: DayNightColor,
)

// The app's profit and loss colours are hard to read as small text on the light background.
private val ProfitOnLight = Color(0xFF08774D)
private val LossOnLight = Color(0xFFC62828)

/** Under System the home screen picks, so a change of the phone's theme needs no redraw. */
fun widgetPalette(mode: ThemeMode, primary: Color?): WidgetPalette {
    val light = primary?.let { FreqLightColorScheme.withPrimary(it, dark = false) } ?: FreqLightColorScheme
    val dark = primary?.let { FreqDarkColorScheme.withPrimary(it, dark = true) } ?: FreqDarkColorScheme

    fun pick(day: Color, night: Color) = when (mode) {
        ThemeMode.SYSTEM -> DayNightColor(day, night)
        ThemeMode.LIGHT -> DayNightColor(day, day)
        ThemeMode.DARK -> DayNightColor(night, night)
    }
    return WidgetPalette(
        background = pick(light.surface, dark.surfaceVariant),
        text = pick(light.onSurface, dark.onSurface),
        muted = pick(light.onSurfaceVariant, dark.onSurfaceVariant),
        divider = pick(light.outline, dark.outline),
        profit = pick(ProfitOnLight, ColorProfit),
        loss = pick(LossOnLight, ColorLoss),
        line = pick(light.primary, dark.primary),
    )
}
