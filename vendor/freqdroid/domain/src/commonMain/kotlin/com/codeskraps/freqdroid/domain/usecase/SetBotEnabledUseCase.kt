package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource

/**
 * Turns a bot on or off. Turning one back on also starts its closed-trade sync, in
 * [SyncNewBotTradesUseCase]'s app-lifetime scope: the app only syncs closed trades at launch
 * (Android) or on coming to the front (iOS), and the open-trades poll only when a trade
 * closes, so a bot re-enabled in Manage bots showed "No closed trades" and a 0/0 win rate
 * until then.
 */
class SetBotEnabledUseCase(
    private val botLocalDataSource: BotLocalDataSource,
    private val syncBotTrades: SyncNewBotTradesUseCase
) {
    suspend operator fun invoke(botId: Long, enabled: Boolean) {
        botLocalDataSource.setEnabled(botId, enabled)
        if (enabled) syncBotTrades(botId)
    }
}
