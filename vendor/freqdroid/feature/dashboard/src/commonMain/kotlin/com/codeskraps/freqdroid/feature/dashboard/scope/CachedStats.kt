package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.sync.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.milliseconds

/** What a Stats page shows: each bot in scope that has a value, oldest-fetched or not. */
internal data class CachedStats<T>(
    /** The bot the page is filtered to; null for all. */
    val scope: Long? = null,
    val perBot: List<Pair<Bot, T>> = emptyList(),
    /** Every bot in scope, with a value or not. */
    val bots: List<Bot> = emptyList(),
    val isLoading: Boolean = true,
    /** Only when there is nothing to show: every bot failed and none has a cached value. */
    val error: String? = null
)

/** How the last fetch for [scope] went. */
internal data class StatsAttempt(val scope: Long?, val failed: Int, val total: Int, val message: String?)

/**
 * The page for [scope] given each bot in it with its cached value (null before its first fetch)
 * and the last fetch. Cached values show whatever the fetch did, so a failed fetch (the phone just
 * woke and has no network yet) keeps the last numbers instead of emptying the page. With nothing
 * cached: loading until a fetch for this scope has finished, then its error if every bot failed.
 */
internal fun <T> cachedStats(scope: Long?, inScope: List<Pair<Bot, T?>>, attempt: StatsAttempt?): CachedStats<T> {
    if (inScope.isEmpty()) return CachedStats(scope, isLoading = false)
    @Suppress("UNCHECKED_CAST")
    val values = inScope.filter { it.second != null } as List<Pair<Bot, T>>
    val bots = inScope.map { it.first }
    if (values.isNotEmpty()) return CachedStats(scope, values, bots, isLoading = false)
    val done = attempt != null && attempt.scope == scope
    return CachedStats(
        scope = scope,
        bots = bots,
        isLoading = !done,
        error = if (done && attempt != null && attempt.failed == attempt.total) attempt.message ?: "Couldn't reach the bot" else null
    )
}

/**
 * A cache-first Stats page, as the Bots tab and Pairs: the page shows the cache ([state]) and
 * holds a [SyncEngine.focus] on [kind] for the bots in scope, so the engine keeps it at most
 * [intervalMs] old while the page is resumed (sooner after a failure, and on a bot's events).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CachedStatsSync<T>(
    botLocalDataSource: BotLocalDataSource,
    private val engine: SyncEngine,
    private val kind: SyncKind,
    private val intervalMs: Long,
    observe: (Long) -> Flow<Cached<T>?>,
) {
    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    private val scope = MutableStateFlow<Long?>(null)
    private var focus: FocusHandle? = null

    val currentScope: StateFlow<Long?> get() = scope

    private val inScope: Flow<Pair<Long?, List<Pair<Bot, T?>>>> =
        combine(botLocalDataSource.observeBots(), scope) { bots, id ->
            id to bots.filter { it.isEnabled && (id == null || it.id == id) }
        }
            .distinctUntilChanged()
            .flatMapLatest { (id, bots) ->
                if (bots.isEmpty()) flowOf(id to emptyList())
                else combine(bots.map { bot -> observe(bot.id).map { bot to it?.value } }) { id to it.toList() }
            }

    val state: Flow<CachedStats<T>> =
        combine(inScope, engine.status) { (id, perBot), status ->
            cachedStats(id, perBot, attemptOf(id, perBot.map { it.first }, status))
        }.distinctUntilChanged()

    /** The engine's last fetch of every bot in scope, once each has had one. */
    private fun attemptOf(id: Long?, bots: List<Bot>, status: Map<SyncKey, SyncStatus>): StatsAttempt? {
        val each = bots.map { status[SyncKey(kind, it.id)] }
        if (each.isEmpty() || each.any { it?.lastAttemptMs == null }) return null
        val errors = each.mapNotNull { it?.lastError }
        return StatsAttempt(id, errors.size, each.size, errors.firstOrNull()?.message)
    }

    fun setScope(botId: Long?) {
        if (scope.value == botId) return
        scope.value = botId
        if (focus != null) {
            stop()
            start()
        }
    }

    fun start() {
        if (focus != null) return
        focus = engine.focus(kind, scope.value?.let { setOf(it) }, intervalMs.milliseconds)
    }

    fun stop() {
        focus?.release()
        focus = null
    }
}
