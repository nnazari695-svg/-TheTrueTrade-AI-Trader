package com.codeskraps.freqdroid.feature.common.theme

/**
 * Where the candle chart draws a trade's buys and sells (Settings → Chart → Buys and sells).
 * Stored by [name] under `chart_marker_placement`. Hyprr has the same setting.
 */
enum class ChartMarkerPlacement {
    /** No buy / sell markers. The open trade's Entry, SL and Liq lines still show. */
    OFF,

    /** Beyond the candle: below the low for a buy, above the high for a sell. */
    CANDLE,

    /** On the candle at the fill price. */
    FILL_PRICE,
    ;

    companion object {
        val DEFAULT = FILL_PRICE
    }
}
