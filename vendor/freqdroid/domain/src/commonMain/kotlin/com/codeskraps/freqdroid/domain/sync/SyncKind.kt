package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.model.Bot

/** One kind of data the app copies from a bot into its cache (docs/design-sync-engine.md). */
enum class SyncKind {
    OpenTrades, Balance, General, ClosedTrades, Performance,
    TotalStake, WalletHistory, StrategyParams, Pairlist, PairLocks
}

data class SyncKey(val kind: SyncKind, val botId: Long)

/** What [SyncEngine] knows about one (kind, bot). Times are epoch ms. */
data class SyncStatus(
    val lastSuccessMs: Long? = null,
    /** When the last fetch ended, whether it worked or not. */
    val lastAttemptMs: Long? = null,
    /** The last fetch's error; null once one works. */
    val lastError: Throwable? = null,
    /** Failed fetches in a row. */
    val failures: Int = 0,
    val inFlight: Boolean = false,
)

sealed interface SyncResult {
    /** Fetched and saved to the cache. */
    data object Fetched : SyncResult

    /** Younger than the caller's maxAge, so nothing was fetched. */
    data object Fresh : SyncResult

    /** The bot is gone. */
    data object NoBot : SyncResult

    data class Failed(val error: Throwable) : SyncResult
}

/** A screen's interest in a kind; [release] it when the screen goes. Releasing twice is fine. */
fun interface FocusHandle {
    fun release()
}

/** Fetches one kind for one bot and saves it to the cache. Throws when the fetch fails. */
fun interface KindFetcher {
    suspend fun fetch(bot: Bot, nowMs: Long)
}
