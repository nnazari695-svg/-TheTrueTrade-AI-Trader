package com.codeskraps.freqdroid.domain.usecase

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Full trade sync for a bot the user has just added, started without waiting for it.
 *
 * It runs in its own app-lifetime [scope], not the caller's: the Add Bot screen closes as soon
 * as the bot is saved, and a sync launched in its viewModelScope was cancelled with it. The
 * new bot then had no closed trades (Overview win rate 0/0, "No closed trades") until the next
 * app resume ran a sync.
 */
class SyncNewBotTradesUseCase(
    private val syncTrades: SyncTradesUseCase,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    operator fun invoke(botId: Long): Job = scope.launch {
        try {
            syncTrades(botId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("SyncNewBotTrades: bot=$botId failed: ${e::class.simpleName}: ${e.message}", e)
        }
    }
}
