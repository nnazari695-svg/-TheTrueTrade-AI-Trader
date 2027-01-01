package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration

/** Asks a backtest server after a job until it ends, only while the app is in front: FreqTrade goes on by itself. */
internal class ServerJobFollower(
    private val bots: BotLocalDataSource,
    private val lifecycle: AppLifecycle,
    private val every: Duration
) {
    /**
     * What [ask] says once it isn't null. Null when [server] was deleted, or is another server or a
     * trading bot by now: its job is nobody's here. An [ask] that throws is a missed answer and is
     * asked again; [unreachable] is called from the third in a row on.
     */
    suspend fun <T : Any> untilEnd(server: Bot, unreachable: () -> Unit, ask: suspend (Bot) -> T?): T? {
        var missed = 0
        while (true) {
            delay(if (missed > MISSES_SHOWN) every * SLOWER else every)
            lifecycle.isForeground.first { it }
            val now = bots.getBotById(server.id)
            if (now == null || now.apiUrl != server.apiUrl || now.kind != BotKind.BACKTEST) return null
            try {
                ask(now)?.let { return it }
                missed = 0
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                missed++
                if (missed >= MISSES_SHOWN) unreachable()
            }
        }
    }

    private companion object {
        /** Missed answers in a row before it's said, and asked less often. FreqTrade is slow to answer while it's busy. */
        const val MISSES_SHOWN = 3
        const val SLOWER = 5
    }
}
