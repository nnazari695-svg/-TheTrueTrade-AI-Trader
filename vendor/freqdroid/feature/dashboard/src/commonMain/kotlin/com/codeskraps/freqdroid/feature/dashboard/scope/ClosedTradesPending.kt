package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether an enabled bot in [scope] (null: all) hasn't had its closed trades fetched since the app
 * started, failed fetches counting as fetched. With no trades cached, a page is then still loading
 * rather than empty: the web starts with none after every reload.
 */
internal fun SyncEngine.closedTradesPending(bots: BotLocalDataSource, scope: Flow<Long?>): Flow<Boolean> =
    combine(bots.observeBots(), scope, status) { all, botId, status ->
        all.any { bot ->
            bot.isEnabled && (botId == null || bot.id == botId) &&
                status[SyncKey(SyncKind.ClosedTrades, bot.id)]?.lastAttemptMs == null
        }
    }.distinctUntilChanged()
