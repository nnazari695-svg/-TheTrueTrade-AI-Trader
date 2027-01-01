package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Each bot's colour (Add/Edit Bot) by name, for tinting its system notifications: the small icon
 * and app name in the shade. Kept current from the bot list; a bot on Default has none, so its
 * notifications keep the system's tint.
 */
class BotNotificationColors(bots: BotLocalDataSource) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** null until the bot list is first read. */
    private val byName = MutableStateFlow<Map<String, Int>?>(null)

    init {
        bots.observeBots()
            .onEach { list -> byName.value = colorsByName(list) }
            .launchIn(scope)
    }

    /**
     * The colour for [botName]'s notifications, or null. Called off the main thread (FCM service,
     * ntfy subscriber), so on a cold start it waits briefly for the bot list instead of skipping.
     */
    fun colorFor(botName: String): Int? {
        val map = byName.value ?: runBlocking {
            withTimeoutOrNull(LOAD_TIMEOUT_MS) { byName.filterNotNull().first() }
        }
        return map?.get(botName)
    }

    private companion object {
        const val LOAD_TIMEOUT_MS = 500L
    }
}
