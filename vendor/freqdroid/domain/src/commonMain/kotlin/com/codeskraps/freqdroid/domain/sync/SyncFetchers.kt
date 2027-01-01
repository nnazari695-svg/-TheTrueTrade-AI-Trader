package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.toSnapshot
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotStatus
import kotlinx.coroutines.CancellationException
import com.codeskraps.freqdroid.domain.usecase.FetchAndSaveTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How old each kind may get with no screen asking. Prices move open trades, balance and general
 * info, so they run on a timer; the rest wait for what changes them (a close, an event) and the
 * floor only covers a missed signal (docs/design-sync-engine.md). Closed trades are fetched when
 * an open trade disappears from /status, and on their floor.
 */
val SYNC_FLOORS: Map<SyncKind, Duration> = mapOf(
    SyncKind.OpenTrades to 10.seconds,
    SyncKind.Balance to 10.seconds,
    SyncKind.General to 60.seconds,
    SyncKind.WalletHistory to 5.minutes,
    SyncKind.Performance to 15.minutes,
    SyncKind.TotalStake to 15.minutes,
    SyncKind.StrategyParams to 30.minutes,
    SyncKind.Pairlist to 60.seconds,
    SyncKind.PairLocks to 60.seconds,
    // A trade that opens and closes between two /status polls is never seen open, so nothing else
    // notices it closed.
    SyncKind.ClosedTrades to 15.minutes,
)

/** What a widget row is made of ([com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase]). */
val WIDGET_KINDS: List<SyncKind> = listOf(SyncKind.OpenTrades, SyncKind.General, SyncKind.Balance)

/** What fetches each kind and where it goes in the cache. */
fun syncFetchers(
    remote: BotStatsRemoteDataSource,
    cache: BotStatsCacheLocalDataSource,
    fetchAndSaveTrades: FetchAndSaveTradesUseCase,
    syncTrades: SyncTradesUseCase,
): Map<SyncKind, KindFetcher> = mapOf(
    SyncKind.OpenTrades to KindFetcher { bot, _ ->
        fetchAndSaveTrades(bot.id)[bot.id]?.let { throw it }
    },
    SyncKind.Balance to KindFetcher { bot, now ->
        cache.saveBalance(bot.id, remote.fetchBalanceInfo(bot), now)
    },
    // Also whether the bot answered: its status on the Bots tab and the widgets.
    SyncKind.General to KindFetcher { bot, now ->
        val status = try {
            // The password couldn't be read back, so there's nothing to log in with.
            if (bot.needsCredentials) throw BotAuthException("The bot needs its password again")
            cache.saveGeneralInfo(bot.id, remote.fetchGeneralInfo(bot).toSnapshot(), now)
            BotStatus.ONLINE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cache.saveStatus(bot.id, if (e is BotAuthException) BotStatus.UNAUTHORIZED else BotStatus.OFFLINE, now)
            throw e
        }
        cache.saveStatus(bot.id, status, now)
    },
    SyncKind.ClosedTrades to KindFetcher { bot, _ ->
        syncTrades(bot.id)[bot.id]?.let { throw it }
    },
    SyncKind.Performance to KindFetcher { bot, now ->
        cache.savePerformance(bot.id, remote.fetchPerformanceStats(bot), now)
    },
    SyncKind.TotalStake to KindFetcher { bot, now ->
        cache.saveTotalStake(bot.id, remote.fetchTotalStake(bot), now)
    },
    SyncKind.WalletHistory to KindFetcher { bot, now ->
        cache.saveWalletHistory(bot.id, remote.fetchWalletHistory(bot), now)
    },
    SyncKind.StrategyParams to KindFetcher { bot, now ->
        cache.saveStrategyParameters(bot.id, remote.fetchStrategyParameters(bot), now)
    },
    SyncKind.Pairlist to KindFetcher { bot, now ->
        cache.savePairlist(bot.id, remote.fetchPairlistInfo(bot), now)
    },
    SyncKind.PairLocks to KindFetcher { bot, now ->
        cache.savePairLocks(bot.id, remote.fetchPairLocks(bot), now)
    },
)
