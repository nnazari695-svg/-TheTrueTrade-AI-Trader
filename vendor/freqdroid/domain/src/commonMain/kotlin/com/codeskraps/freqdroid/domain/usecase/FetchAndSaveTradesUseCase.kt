package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource

class FetchAndSaveTradesUseCase(
    private val remoteDataSource: TradeRemoteDataSource,
    private val localDataSource: TradeLocalDataSource,
    private val syncClosedTrades: SyncTradesUseCase
) {
    // botId = null → all enabled bots; <id> → that bot only (single-bot screens).
    /** Returns why each bot it couldn't reach failed. */
    suspend operator fun invoke(botId: Long? = null): Map<Long, Throwable> {
        val perBot = remoteDataSource.fetchOpenTrades(botId)
        val failures = mutableMapOf<Long, Throwable>()
        for ((id, result) in perBot) {
            // Skip pruning when the bot was unreachable so we don't wipe legit open trades.
            val page = result.getOrElse { failures[id] = it; null } ?: continue
            val openTrades = page.trades
            val keepTradeIds = openTrades.map { it.tradeId }.toSet()
            localDataSource.saveTrades(openTrades)
            // Open trades' fills too, so the Fills tab doesn't wait for the trade to close.
            localDataSource.saveFills(page.fills)
            // A locally open trade missing from /status has most likely just closed. Pull
            // closed trades first so the row flips to closed instead of vanishing until
            // the next full sync; whatever is still stale afterwards gets pruned.
            if ((localDataSource.getOpenTradeIdsForBot(id) - keepTradeIds).isNotEmpty()) {
                syncClosedTrades(id)
            }
            // Still open locally but gone from /status and from closed trades: deleted on the
            // bot. Its fills go with it.
            (localDataSource.getOpenTradeIdsForBot(id) - keepTradeIds)
                .forEach { localDataSource.deleteFillsForTrade(id, it) }
            localDataSource.pruneStaleOpenTrades(botId = id, keepTradeIds = keepTradeIds)
        }
        return failures
    }
}
