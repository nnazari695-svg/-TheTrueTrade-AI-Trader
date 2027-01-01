package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.sync.WIDGET_KINDS
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Fetches what the home-screen widgets show, for every enabled bot, in the background.
 *
 * Closed trades (today's profit and the charts) are up to 500 trades a fetch, too much for every
 * 15 minutes: they're fetched only for a bot whose `/profit` counts more of them than are cached.
 */
class RefreshWidgetsUseCase(
    private val engine: SyncEngine,
    private val bots: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val trades: TradeLocalDataSource,
) {
    suspend operator fun invoke() = coroutineScope {
        bots.getEnabledBots().forEach { bot ->
            launch {
                engine.refreshAll(WIDGET_KINDS, bot.id)
                val closed = cache.observeGeneralInfo(bot.id).first()?.value?.closedTradeCount ?: 0
                if (closed > trades.getClosedTradeCountForBot(bot.id)) {
                    engine.refresh(SyncKind.ClosedTrades, bot.id)
                }
            }
        }
    }
}
