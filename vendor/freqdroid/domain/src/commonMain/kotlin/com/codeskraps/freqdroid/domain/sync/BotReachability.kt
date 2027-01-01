package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotStatus

/**
 * Whether a bot answers, from [SyncEngine]'s last general and balance fetches; null before
 * either. A bot that gave its general info but answers the balance with an error (no such route,
 * the exchange's prices missing) is still online. Cached numbers stay on screen whatever this says.
 */
fun botStatusOf(general: SyncStatus?, balance: SyncStatus?): BotStatus? {
    val each = listOfNotNull(general, balance).filter { it.lastAttemptMs != null }
    if (each.isEmpty()) return null
    val errors = each.mapNotNull { it.lastError }
    return when {
        errors.any { it is BotAuthException } -> BotStatus.UNAUTHORIZED
        general?.lastAttemptMs != null && general.lastError == null && balance?.lastError is BotApiException ->
            BotStatus.ONLINE
        errors.isNotEmpty() -> BotStatus.OFFLINE
        else -> BotStatus.ONLINE
    }
}

/** [botStatusOf] for [botId] from [SyncEngine.status]. */
fun Map<SyncKey, SyncStatus>.botStatus(botId: Long): BotStatus? =
    botStatusOf(this[SyncKey(SyncKind.General, botId)], this[SyncKey(SyncKind.Balance, botId)])
