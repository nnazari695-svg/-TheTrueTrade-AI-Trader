package com.codeskraps.freqdroid.ntfy

import android.content.Context
import com.codeskraps.freqdroid.core.notifications.BotNotificationChannels
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * App-lifetime singleton that keeps Android notification channels in sync
 * with the user's bot list:
 *
 * - On first launch after the per-bot-channels migration, deletes the legacy
 *   shared `freqdroid_ntfy` channel exactly once.
 * - Whenever the bot list changes, reconciles the system channels — anything
 *   matching `freqdroid_bot_*` whose ID doesn't correspond to a current bot
 *   gets deleted. This self-heals rename and delete without each UI site
 *   needing to remember to clean up.
 */
class BotChannelCoordinator(
    private val context: Context,
    private val botLocalDataSource: BotLocalDataSource
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        BotNotificationChannels.deleteLegacyChannelOnce(context)
        botLocalDataSource.observeBots()
            .onEach { bots ->
                BotNotificationChannels.reconcile(context, bots.map { it.name })
            }
            .launchIn(scope)
    }
}
