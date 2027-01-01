package com.codeskraps.freqdroid.feature.dashboard.wallethistory

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStats
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.dashboard.scope.SavedChartWindow
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.walletPoint
import com.codeskraps.freqdroid.domain.model.withLive
import com.codeskraps.freqdroid.feature.common.ui.WalletChartPoint
import com.codeskraps.freqdroid.feature.common.ui.WalletSeries
import com.codeskraps.freqdroid.feature.common.ui.parseColorOrNull
import com.codeskraps.freqdroid.feature.common.ui.walletSeriesPalette
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SYNC_INTERVAL_MS = 60_000L
// Daily seed for palette — derived once and updated when bot list changes.
// We derive bot colors from the theme primary so they match accent color.
private val DEFAULT_SEED_COLOR = Color(0xFF12BB7B)

class WalletHistoryViewModel(
    botLocalDataSource: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val settings: SettingsLocalDataSource,
    engine: SyncEngine
) : ViewModel() {

    private val _state = MutableStateFlow(WalletHistoryState())
    val state: StateFlow<WalletHistoryState> = _state.asStateFlow()

    private val seedColor = MutableStateFlow(DEFAULT_SEED_COLOR)

    private val window = SavedChartWindow(settings, viewModelScope, ViewStateKeys::statsEquityWindow)

    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.WalletHistory, SYNC_INTERVAL_MS,
        observe = cache::observeWalletHistory
    )

    init {
        viewModelScope.launch {
            combine(sync.state, seedColor, balancesNow(botLocalDataSource), ::Triple)
                .collect { (stats, seed, now) -> show(stats, seed, now) }
        }
    }

    /** Each enabled bot's balance now, where its line ends. The engine keeps it fresh for every screen. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun balancesNow(bots: BotLocalDataSource): Flow<Map<Long, WalletPoint>> = bots.observeBots()
        .map { all -> all.filter { it.isEnabled }.map { it.id } }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyMap())
            else combine(ids.map { id -> cache.observeBalance(id).map { id to it?.value?.walletPoint(it.fetchedAtMs) } }) { each ->
                each.mapNotNull { (id, point) -> point?.let { id to it } }.toMap()
            }
        }
        .distinctUntilChanged()

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    fun setScope(botId: Long?) = sync.setScope(botId)

    /** A Stats period still to show: the window goes to it once there are points. */
    private var pendingPeriod: StatsPeriod? = null
    private var shownPeriod: StatsPeriod? = null

    /** The Stats period: the window opens on it (All: the whole history); the selector still moves. */
    fun setPeriod(value: StatsPeriod) {
        if (value == shownPeriod) return
        pendingPeriod = value
        applyPeriod()
    }

    private fun applyPeriod() {
        val period = pendingPeriod ?: return
        val timestamps = _state.value.timestamps
        if (timestamps.isEmpty()) return
        pendingPeriod = null
        val first = shownPeriod == null
        shownPeriod = period
        val window = period.window(currentTimeMillis())
        // The first time, with All, the saved window stays as the user left it.
        if (window == null && first) return
        val start = if (window == null) 0 else timestamps.indexOfFirst { it >= window.fromMs }.takeIf { it >= 0 } ?: timestamps.lastIndex
        val toMs = window?.toMs
        val end = if (toMs == null) timestamps.lastIndex else timestamps.indexOfLast { it <= toMs }.coerceAtLeast(start)
        setWindow(start, maxOf(start, end))
    }

    fun startAutoSync(seedColor: Color = DEFAULT_SEED_COLOR) {
        this.seedColor.value = seedColor
        sync.start()
    }

    fun stopAutoSync() = sync.stop()

    fun setWindow(start: Int, end: Int) {
        val size = _state.value.timestamps.size
        if (size == 0) return
        _state.update {
            it.copy(
                windowStart = start.coerceIn(0, size - 1),
                windowEnd = end.coerceIn(0, size - 1)
            )
        }
        val current = _state.value
        window.update(current.timestamps, current.windowStart, current.windowEnd)
    }

    override fun onCleared() {
        window.flush()
    }

    private fun show(stats: CachedStats<WalletHistory>, seedColor: Color, balancesNow: Map<Long, WalletPoint>) {
        // Each bot's own colour (Add/Edit Bot); a bot on Default takes one from the hue wheel,
        // in a stable order by botId, whether or not it has history yet.
        val ordered = stats.bots.sortedBy { it.id }
        val palette = walletSeriesPalette(seedColor, ordered.size)
        val colorByBotId = ordered.mapIndexed { idx, bot ->
            bot.id to (parseColorOrNull(bot.color) ?: palette[idx])
        }.toMap()
        val results = stats.perBot.sortedBy { it.first.id }

        val series = results.mapNotNull { (bot, history) ->
            val pts = history.points
            if (pts.isEmpty()) return@mapNotNull null
            val line = pts.withLive(balancesNow[bot.id])
            WalletSeries(
                label = bot.name,
                color = colorByBotId[bot.id] ?: seedColor,
                points = line.map { WalletChartPoint(it.timestampMs, it.totalQuote) },
                startingBalance = pts.first().totalQuote,
                endsLive = line.size > pts.size
            )
        }

        val unsupported = results.filter { it.second.unsupportedReason != null }
        val unsupportedReason = unsupported.firstNotNullOfOrNull { it.second.unsupportedReason }

        // Use the latest capture_start_ts seen across bots (most are 0 / null on older bots)
        val captureStart = results.mapNotNull { it.second.captureStartMs }.maxOrNull()
        // Pick first non-blank stake currency for the axis label
        val stake = results.map { it.second.stakeCurrency }.firstOrNull { it.isNotBlank() } ?: ""

        // Slot ticks for the range selector: union of all recorded timestamps, sorted.
        val timestamps = results.flatMap { (_, history) -> history.points.map { it.timestampMs } }
            .distinct()
            .sorted()
        // The window saved for this scope, by time: the same stretch as new points come.
        val (newStart, newEnd) = window.indicesFor(stats.scope, timestamps)

        _state.update { current ->
            current.copy(
                series = series,
                timestamps = timestamps,
                windowStart = newStart,
                windowEnd = newEnd,
                captureStartMs = captureStart,
                stakeCurrency = stake,
                unsupportedBots = unsupported.map { it.first.name },
                unsupportedReason = unsupportedReason,
                isLoading = stats.isLoading,
                error = stats.error
            )
        }
        applyPeriod()
    }
}
