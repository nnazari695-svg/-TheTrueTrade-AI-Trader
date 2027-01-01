package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource

/**
 * A full re-sync of one bot: drop what the app keeps of it, then fetch its closed and open
 * trades again. For a bot restarted on a fresh database: syncing only adds and updates, so its
 * old trades (whose ids the new ones reuse) would otherwise stay.
 */
class ResyncBotUseCase(
    private val botLocalDataSource: BotLocalDataSource,
    private val syncTrades: SyncTradesUseCase,
    private val fetchAndSaveTrades: FetchAndSaveTradesUseCase
) {
    suspend operator fun invoke(botId: Long) {
        botLocalDataSource.clearBotData(botId)
        syncTrades(botId)
        fetchAndSaveTrades(botId)
    }
}
