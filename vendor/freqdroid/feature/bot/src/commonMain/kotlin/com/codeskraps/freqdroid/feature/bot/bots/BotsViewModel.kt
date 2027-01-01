package com.codeskraps.freqdroid.feature.bot.bots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotEnabledUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotKindUseCase
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/** How often the Bots screen re-checks every enabled bot while it's on screen. */
private val REFRESH_INTERVAL = 15.seconds
private val ROW_KINDS = listOf(SyncKind.General, SyncKind.Balance)

internal const val LAST_ENABLED_BOT_MESSAGE = "At least one bot has to stay enabled"

/**
 * @property status null until the bot has been checked once (no cached stats row yet), so
 * the card says "Checking…" instead of claiming the bot is offline.
 */
data class BotListItem(
    val bot: Bot,
    val status: BotStatus?,
    /** Offline as a bot, but its server answers in webserver mode: the user decides whether to move it. */
    val nowBacktest: Boolean = false
)

data class BotsState(
    val bots: List<BotListItem> = emptyList(),
    /** The backtest servers, listed apart; whether each answers is on the Backtest tab. */
    val backtestServers: List<Bot> = emptyList(),
    val snackbarMessage: String? = null
)

internal fun buildBotListItems(bots: List<Bot>, stats: List<BotStats>): List<BotListItem> {
    val statsById = stats.associateBy { it.bot.id }
    return bots.map { bot ->
        BotListItem(
            bot = bot,
            status = if (bot.needsCredentials) BotStatus.UNAUTHORIZED
            else statsById[bot.id]?.status
        )
    }
}

/** True when [id] is the only enabled bot, so turning it off would leave none. */
internal fun isLastEnabledBot(bots: List<Bot>, id: Long): Boolean =
    bots.filter { it.isEnabled }.map { it.id } == listOf(id)

class BotsViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val observeBotStats: ObserveBotStatsUseCase,
    private val setBotEnabled: SetBotEnabledUseCase,
    private val engine: SyncEngine,
    private val remote: BotStatsRemoteDataSource,
    private val setBotKind: SetBotKindUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(BotsState())
    val state: StateFlow<BotsState> = _state.asStateFlow()

    private val focuses = mutableListOf<FocusHandle>()

    /** Bots seen offline whose server turned out to be in webserver mode. */
    private val nowBacktest = MutableStateFlow<Set<Long>>(emptySet())
    /** The offline bots being asked what their server is, while the screen shows. */
    private val asking = mutableMapOf<Long, Job>()

    init {
        viewModelScope.launch {
            // Both lists from one read: a bot that moves is never in both, which would give the
            // screen's list the same row twice.
            combine(botLocalDataSource.observeAllBots(), observeBotStats(), nowBacktest) { all, stats, moved ->
                val (trading, servers) = all.partition { it.kind == BotKind.TRADING }
                buildBotListItems(trading, stats).map { it.copy(nowBacktest = it.bot.id in moved) } to servers
            }.collect { (items, servers) ->
                _state.update { it.copy(bots = items, backtestServers = servers) }
                askOfflineBotsTheirKind()
            }
        }
    }

    /**
     * A bot started again as a webserver refuses every trading call, so it only looks offline.
     * Asks each offline one every [REFRESH_INTERVAL] while the screen shows, until it turns out to
     * be one or is back: its server may still be starting.
     */
    private fun askOfflineBotsTheirKind() {
        val offline = _state.value.bots.filter { it.status == BotStatus.OFFLINE && it.bot.isEnabled }.map { it.bot }
        val ids = offline.map { it.id }.toSet()
        (asking.keys - ids).forEach { asking.remove(it)?.cancel() }
        nowBacktest.update { it intersect ids }
        // Only while the screen shows (startAutoRefresh).
        if (focuses.isEmpty()) return
        offline.filter { it.id !in asking }.forEach { bot ->
            asking[bot.id] = viewModelScope.launch {
                while (kindOf(bot) != BotKind.BACKTEST) delay(REFRESH_INTERVAL)
                nowBacktest.update { it + bot.id }
            }
        }
    }

    /** What [bot]'s server says it is; null when it doesn't answer. */
    private suspend fun kindOf(bot: Bot): BotKind? = try {
        remote.fetchBotKind(bot)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun moveToBacktest(id: Long) {
        viewModelScope.launch {
            setBotKind(id, BotKind.BACKTEST)
        }
    }

    /**
     * Keeps every enabled bot's row (general info, which also says whether it answered, and
     * balance) at most [REFRESH_INTERVAL] old until [stopAutoRefresh] (the engine's floors are
     * 60 s and 10 s). The screen drives this from its lifecycle, so a single failed
     * check doesn't leave a working bot showing Offline for long.
     */
    fun startAutoRefresh() {
        if (focuses.isEmpty()) ROW_KINDS.forEach { focuses += engine.focus(it, null, REFRESH_INTERVAL) }
        askOfflineBotsTheirKind()
    }

    fun stopAutoRefresh() {
        focuses.forEach { it.release() }
        focuses.clear()
        asking.values.forEach { it.cancel() }
        asking.clear()
    }

    fun toggleEnabled(id: Long, enabled: Boolean) {
        if (!enabled && isLastEnabledBot(_state.value.bots.map { it.bot }, id)) {
            _state.update { it.copy(snackbarMessage = LAST_ENABLED_BOT_MESSAGE) }
            return
        }
        viewModelScope.launch {
            setBotEnabled(id, enabled)
            if (enabled) engine.refreshAll(ROW_KINDS, id)
        }
    }

    fun snackbarMessageShown() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun deleteBot(id: Long) {
        val name = with(_state.value) { bots.map { it.bot } + backtestServers }.find { it.id == id }?.name ?: "Bot"
        viewModelScope.launch {
            botLocalDataSource.deleteBot(id)
            // Deleting the last bot needs nothing here: the app goes back to Add Bot on its own.
            _state.update { it.copy(snackbarMessage = "$name deleted") }
        }
    }

    fun moveUp(id: Long) = reorder(id, -1)

    fun moveDown(id: Long) = reorder(id, 1)

    private fun reorder(id: Long, delta: Int) {
        val bots = _state.value.bots.toMutableList()
        val index = bots.indexOfFirst { it.bot.id == id }.takeIf { it >= 0 } ?: return
        val newIndex = (index + delta).coerceIn(0, bots.lastIndex)
        if (newIndex == index) return
        val item = bots.removeAt(index)
        bots.add(newIndex, item)
        _state.update { it.copy(bots = bots) }
        viewModelScope.launch {
            botLocalDataSource.updateBotOrder(bots.map { it.bot.id })
        }
    }
}
