package com.codeskraps.freqdroid.domain.model

/** `/api/v1/health`. Timestamps are epoch seconds, as FreqTrade sends them. */
data class BotHealth(
    /** Start of the bot's last main-loop iteration; `null` before the first one. */
    val lastProcessTs: Long?,
    /** When the bot first started trading (persisted across restarts). */
    val botStartTs: Long?
) {
    /**
     * True when a running or paused bot hasn't completed a loop iteration for [thresholdMs].
     * The main loop normally ticks every few seconds (`internals.process_throttle_secs`), so a
     * gap of minutes means it is hung, stuck on the exchange, or its clock is off.
     *
     * A paused bot still runs its loop (it handles open trades, only without new entries), so
     * it counts. A stopped bot doesn't process, and that's expected.
     */
    fun isStalled(nowMs: Long, botState: String?, thresholdMs: Long = STALL_THRESHOLD_MS): Boolean {
        val processing = botState.equals("running", ignoreCase = true) || botState.equals("paused", ignoreCase = true)
        if (!processing) return false
        val last = lastProcessTs ?: return false
        if (last <= 0L) return false
        return nowMs - last * 1000L > thresholdMs
    }

    companion object {
        const val STALL_THRESHOLD_MS: Long = 5L * 60 * 1000
    }
}
