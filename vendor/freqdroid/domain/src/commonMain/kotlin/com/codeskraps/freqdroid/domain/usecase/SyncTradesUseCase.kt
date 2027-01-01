package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.sync.ClosedTradesGeneration

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class SyncTradesUseCase(
    private val remoteDataSource: TradeRemoteDataSource,
    private val localDataSource: TradeLocalDataSource,
    private val botLocalDataSource: BotLocalDataSource,
    /** Goes up for a bot when this saves closed trades it didn't have. */
    private val closedTrades: ClosedTradesGeneration? = null
) {
    companion object {
        private const val PAGE_SIZE = 500
    }

    // botId = null → sync all enabled bots (e.g. on app launch)
    // botId = <id> → sync that specific bot only (e.g. after adding a new bot)
    /**
     * Returns why each bot it couldn't sync failed, so [com.codeskraps.freqdroid.domain.sync.SyncEngine]
     * counts it as a failure and tries again soon, instead of waiting the closed trades' floor.
     */
    suspend operator fun invoke(botId: Long? = null): Map<Long, Throwable> = coroutineScope {
        val bots = if (botId != null) {
            botLocalDataSource.getBotById(botId)?.let { listOf(it) } ?: emptyList()
        } else {
            botLocalDataSource.getEnabledBots()
        }
        Napier.d("SyncTrades: found ${bots.size} bot(s): ${bots.map { it.name }}")
        bots.map { bot ->
            async {
                try {
                    syncBot(bot)
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Napier.e("SyncTrades: bot=${bot.name} failed: ${e::class.simpleName}: ${e.message}", e)
                    bot.id to e
                }
            }
        }.mapNotNull { it.await() }.toMap()
    }

    // FreqTrade's /trades lists closed trades only, ordered by id, and total_trades
    // counts them — so it is directly comparable with the local closed count.
    private suspend fun syncBot(bot: Bot) {
        val closedBefore = localDataSource.getClosedTradeCountForBot(bot.id)
        syncClosed(bot)
        // Saving is an upsert, so the count only grows for trades that weren't closed here.
        if (localDataSource.getClosedTradeCountForBot(bot.id) > closedBefore) closedTrades?.bump(bot.id)
    }

    private suspend fun syncClosed(bot: Bot) {
        val probe = remoteDataSource.fetchTrades(bot, limit = 1, offset = 0)
        val totalTrades = probe.totalTrades
        Napier.d("SyncTrades: bot=${bot.name} (${bot.id}) totalTrades=$totalTrades")

        if (totalTrades == 0) return

        if (localDataSource.getClosedTradeCountForBot(bot.id) == 0) {
            // First time — fetch everything
            fullFetch(bot, totalTrades)
            return
        }

        // The tail (highest ids) picks up most new closes cheaply.
        val tailOffset = maxOf(0, totalTrades - PAGE_SIZE)
        tailFetch(bot, tailOffset)

        // Still short: an earlier full fetch was interrupted, or a long-held trade with
        // an id below the tail closed. Backfill everything (upserts are idempotent).
        val localClosed = localDataSource.getClosedTradeCountForBot(bot.id)
        if (localClosed < totalTrades) {
            Napier.d("SyncTrades: bot=${bot.name} has $localClosed of $totalTrades closed trades, backfilling")
            fullFetch(bot, totalTrades)
        }
    }

    private suspend fun fullFetch(bot: Bot, totalTrades: Int) {
        Napier.d("SyncTrades: fullFetch starting for bot=${bot.name}, total=$totalTrades")
        var offset = 0
        while (offset < totalTrades) {
            val page = remoteDataSource.fetchTrades(bot, PAGE_SIZE, offset)
            Napier.d("SyncTrades: fullFetch page: ${page.trades.size} trades at offset=$offset")
            if (page.trades.isEmpty()) break
            localDataSource.saveTrades(page.trades)
            localDataSource.saveFills(page.fills)
            offset += page.trades.size
        }
        Napier.d("SyncTrades: fullFetch done for bot=${bot.name}")
    }

    private suspend fun tailFetch(bot: Bot, offset: Int) {
        Napier.d("SyncTrades: tailFetch starting for bot=${bot.name}, offset=$offset")
        val page = remoteDataSource.fetchTrades(bot, PAGE_SIZE, offset)
        Napier.d("SyncTrades: tailFetch got ${page.trades.size} trades")
        if (page.trades.isNotEmpty()) {
            localDataSource.saveTrades(page.trades)
            localDataSource.saveFills(page.fills)
        }
    }
}
