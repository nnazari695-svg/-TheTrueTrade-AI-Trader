package com.codeskraps.freqdroid.feature.dashboard.wallethistory

import com.codeskraps.freqdroid.feature.common.ui.WalletSeries

data class WalletHistoryState(
    val series: List<WalletSeries> = emptyList(),
    /**
     * Sorted, distinct timestamps of every series' recorded points: slot ticks for the range selector.
     * The balance now isn't one, so the selector and its saved window don't move with each fetch.
     */
    val timestamps: List<Long> = emptyList(),
    /** Visible window into [timestamps]: indices [windowStart, windowEnd] inclusive. */
    val windowStart: Int = 0,
    val windowEnd: Int = 0,
    val captureStartMs: Long? = null,
    val stakeCurrency: String = "",
    /** Bots left out because their FreqTrade is too old for `/historic_balance`. */
    val unsupportedBots: List<String> = emptyList(),
    /** The "Requires FreqTrade …" line for [unsupportedBots]. */
    val unsupportedReason: String? = null,
    val isLoading: Boolean = true,
    val error: String? = null
) {
    /** The visible window's first moment. */
    val windowStartMs: Long? get() = timestamps.getOrNull(windowStart)

    /** The visible window's last moment: a window up to the newest recorded point goes on to the balance now. */
    val windowEndMs: Long? get() = if (windowEnd == timestamps.lastIndex) endMs else timestamps.getOrNull(windowEnd)

    /** The last moment of any series, the balance now included. */
    val endMs: Long? get() = series.mapNotNull { it.points.lastOrNull()?.timestampMs }.maxOrNull()
}
