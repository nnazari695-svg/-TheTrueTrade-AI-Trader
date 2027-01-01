package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.BotKind

/**
 * Moves a saved bot between the trading bots and the backtest servers, when its server was
 * started again in the other mode. What was cached from it goes (the store does that), so a bot
 * back to trading gets its closed trades again, as when it's turned back on.
 */
class SetBotKindUseCase(
    private val botLocalDataSource: BotLocalDataSource,
    private val syncBotTrades: SyncNewBotTradesUseCase
) {
    suspend operator fun invoke(botId: Long, kind: BotKind) {
        val bot = botLocalDataSource.getBotById(botId) ?: return
        if (bot.kind == kind) return
        botLocalDataSource.updateBot(bot.copy(kind = kind))
        if (kind == BotKind.TRADING && bot.isEnabled) syncBotTrades(botId)
    }
}
