package com.codeskraps.freqdroid.feature.dashboard.botcomparison

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.openProfitRatioOf
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.sync.SyncStatus
import com.codeskraps.freqdroid.domain.sync.botStatusOf
import com.codeskraps.freqdroid.feature.common.ui.TradeActionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private val SYNC_INTERVAL = 5.seconds

/** The kinds the Dashboard keeps fresh for every enabled bot while it is on screen. */
private val DASHBOARD_KINDS = listOf(SyncKind.OpenTrades, SyncKind.General, SyncKind.Balance)

/** A bot's row status: [botStatusOf], null before the engine has fetched. */
internal fun dashboardStatus(general: SyncStatus?, balance: SyncStatus?): BotStatus? = botStatusOf(general, balance)

class DashboardViewModel(
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val botLocalDataSource: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val tradeActionDataSource: TradeActionDataSource,
    private val engine: SyncEngine
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    // Per-bot connectivity from the engine's fetches. Cache contents persist independently, so
    // a transient failure flips status to OFFLINE/UNAUTHORIZED without wiping the numbers.
    private val perBotStatus: Flow<Map<Long, BotStatus>> = engine.status.map { all ->
        all.keys.map { it.botId }.toSet().mapNotNull { id ->
            dashboardStatus(all[SyncKey(SyncKind.General, id)], all[SyncKey(SyncKind.Balance, id)])
                ?.let { id to it }
        }.toMap()
    }.distinctUntilChanged()

    private val focuses = mutableListOf<FocusHandle>()

    init {
        observeOpenTrades()
        observeBotStats()
    }

    private fun observeOpenTrades() {
        viewModelScope.launch {
            tradeLocalDataSource.observeOpenTrades().collect { trades ->
                _state.update { it.copy(openTrades = trades) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeBotStats() {
        val perBotCache: Flow<List<BotCacheState>> = botLocalDataSource.observeBots()
            .map { all -> all.filter { it.isEnabled } }
            .flatMapLatest { bots ->
                if (bots.isEmpty()) flowOf(emptyList())
                else combine(bots.map { perBotCacheFlow(it) }) { it.toList() }
            }

        viewModelScope.launch {
            combine(
                perBotCache,
                tradeLocalDataSource.observeOpenTrades(),
                perBotStatus
            ) { perBot, openTrades, statuses ->
                perBot.map { (bot, general, balance) ->
                    val effectiveStatus = statuses[bot.id] ?: defaultStatus(general)
                    buildBotStats(
                        bot = bot,
                        general = general,
                        balance = balance,
                        openTradesForBot = openTrades.filter { it.botId == bot.id },
                        status = effectiveStatus
                    )
                }
            }.collect { stats ->
                _state.update { it.copy(botStats = stats, isLoading = false) }
            }
        }
    }

    private fun perBotCacheFlow(bot: Bot): Flow<BotCacheState> =
        combine(
            cache.observeGeneralInfo(bot.id),
            cache.observeBalance(bot.id)
        ) { generalCached, balanceCached ->
            BotCacheState(bot, generalCached?.value, balanceCached?.value)
        }

    private fun defaultStatus(general: BotGeneralInfoSnapshot?): BotStatus =
        if (general != null) BotStatus.ONLINE else BotStatus.OFFLINE

    private fun buildBotStats(
        bot: Bot,
        general: BotGeneralInfoSnapshot?,
        balance: BalanceInfo?,
        openTradesForBot: List<Trade>,
        status: BotStatus
    ): BotStats {
        val openProfitAbs = (general?.profitAllCoin ?: 0.0) - (general?.profitClosedCoin ?: 0.0)
        val openProfitRatio = openProfitRatioOf(openTradesForBot)
        val stakeCurrency = general?.stakeCurrency
            ?.takeIf { it.isNotEmpty() }
            ?: balance?.stakeCurrency.orEmpty()
        return BotStats(
            bot = bot,
            status = status,
            isLive = general?.isLive ?: false,
            openCount = openTradesForBot.size,
            maxCount = general?.maxOpenTrades ?: 0,
            totalTrades = general?.tradeCount ?: 0,
            openProfitRatio = openProfitRatio,
            openProfitAbs = openProfitAbs,
            closedProfitRatio = general?.profitClosedRatio ?: 0.0,
            closedProfitAbs = general?.profitClosedCoin ?: 0.0,
            balance = balance?.total ?: 0.0,
            stakeCurrency = stakeCurrency,
            winningTrades = general?.winningTrades ?: 0,
            losingTrades = general?.losingTrades ?: 0
        )
    }

    fun startAutoSync() {
        if (focuses.isNotEmpty()) return
        DASHBOARD_KINDS.forEach { focuses += engine.focus(it, null, SYNC_INTERVAL) }
    }

    fun stopAutoSync() {
        focuses.forEach { it.release() }
        focuses.clear()
    }

    val tradeActions = TradeActionHandler(viewModelScope, tradeActionDataSource)

    private data class BotCacheState(
        val bot: Bot,
        val general: BotGeneralInfoSnapshot?,
        val balance: BalanceInfo?
    )
}
