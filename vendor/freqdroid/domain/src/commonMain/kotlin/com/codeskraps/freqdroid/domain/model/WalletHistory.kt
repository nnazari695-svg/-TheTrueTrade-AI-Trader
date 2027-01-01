package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class WalletPoint(
    val timestampMs: Long,
    val totalQuote: Double
)

@Serializable
data class WalletHistory(
    val points: List<WalletPoint>,
    val captureStartMs: Long?,
    val stakeCurrency: String,
    /**
     * Set instead of [points] when the bot is too old for `/historic_balance`, e.g.
     * "Requires FreqTrade 2026.4+". Defaulted so cached snapshots from before it decode.
     */
    val unsupportedReason: String? = null
)

/** The balance as a point of the wallet history, at [atMs] (when it was fetched); null when its total is unknown. */
fun BalanceInfo.walletPoint(atMs: Long): WalletPoint? = managedTotal?.let { WalletPoint(atMs, it) }

/**
 * A wallet history (oldest first) up to the balance now: FreqTrade records it once a day, so its
 * last point can be a day old. [live] is left out when it's older than that point, and without a history.
 */
fun List<WalletPoint>.withLive(live: WalletPoint?): List<WalletPoint> {
    val latest = lastOrNull() ?: return this
    return if (live != null && live.timestampMs > latest.timestampMs) this + live else this
}
