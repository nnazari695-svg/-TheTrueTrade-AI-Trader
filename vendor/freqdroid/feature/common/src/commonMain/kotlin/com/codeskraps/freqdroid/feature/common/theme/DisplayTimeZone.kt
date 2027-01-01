package com.codeskraps.freqdroid.feature.common.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.koin.compose.koinInject

/**
 * Which time the app shows the bot's times in (Settings → Appearance → Time zone): trade, order,
 * fill and lock times, the drawdown dates, and the candle chart's time axis and crosshair.
 * Stored by [name] under `chart_time_zone`, its key from when only the chart had it. Hyprr has
 * the same setting for its chart.
 *
 * Day buckets (Stats → Profit) stay on UTC days either way, as FreqTrade counts them.
 */
enum class DisplayTimeZone {
    /** The phone's time zone. */
    LOCAL,

    /** UTC, FreqTrade's time: candles and the bot's day start on UTC hours. */
    UTC,
    ;

    companion object {
        val DEFAULT = LOCAL
    }
}

/** The [DisplayTimeZone] picked in Settings, following changes. */
@Composable
fun rememberDisplayTimeZone(): DisplayTimeZone {
    val uiPrefs: UiPrefs = koinInject()
    val zone by uiPrefs.timeZone.collectAsState()
    return zone
}
