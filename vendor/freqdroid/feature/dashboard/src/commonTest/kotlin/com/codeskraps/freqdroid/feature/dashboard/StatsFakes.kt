package com.codeskraps.freqdroid.feature.dashboard

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.sync.KindFetcher
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope

internal fun bot(id: Long, name: String = "Bot$id", enabled: Boolean = true, color: String? = null) =
    Bot(id = id, name = name, apiUrl = "", username = "", password = "", isEnabled = enabled, color = color)

internal fun closedTrade(
    botId: Long,
    tradeId: Int,
    profitAbs: Double = 1.0,
    closeDate: String = "2026-10-02 12:00:00",
    openDate: String = "2026-10-01 12:00:00",
    profitRatio: Double = profitAbs / 100.0,
    isShort: Boolean = false,
) = Trade(
    botId = botId, tradeId = tradeId, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
    openDate = openDate, closeDate = closeDate, openRate = 97_000.0, closeRate = 98_000.0,
    profitAbs = profitAbs, profitRatio = profitRatio, isOpen = false, leverage = null,
    isShort = isShort, enterTag = null, exitReason = null,
)

internal fun openTrade(botId: Long, tradeId: Int, profitAbs: Double = 1.0) = Trade(
    botId = botId, tradeId = tradeId, pair = "ETH/USDT", stakeAmount = 100.0, amount = 0.01,
    openDate = "2026-10-03 12:00:00", closeDate = null, openRate = 3_000.0, closeRate = null,
    profitAbs = profitAbs, profitRatio = 0.0, isOpen = true, leverage = null, isShort = false,
    enterTag = null, exitReason = null,
)

internal class FakeBots(bots: List<Bot>) : BotLocalDataSource {
    val bots = MutableStateFlow(bots)
    override fun observeBots(): Flow<List<Bot>> = bots
    override suspend fun getBots() = bots.value
    override suspend fun getEnabledBots() = bots.value.filter { it.isEnabled }
    override suspend fun getBotById(id: Long): Bot? = bots.value.firstOrNull { it.id == id }
    override suspend fun existsByUrl(apiUrl: String) = false
    override suspend fun insertBot(bot: Bot) = 0L
    override suspend fun setEnabled(id: Long, enabled: Boolean) = Unit
    override suspend fun deleteBot(id: Long) = Unit
    override suspend fun hasBots() = bots.value.isNotEmpty()
    override suspend fun updateBotOrder(orderedIds: List<Long>) = Unit
    override suspend fun updateBotName(id: Long, name: String) = Unit
    override suspend fun updateBot(bot: Bot) = Unit
}

internal class FakeSettings : SettingsLocalDataSource {
    val values = mutableMapOf<String, String>()
    override fun getString(key: String, default: String) = values[key] ?: default
    override fun putString(key: String, value: String) { values[key] = value }
    override fun getSecret(key: String): String? = null
    override fun putSecret(key: String, value: String) = Unit
}

/** Cached trades in memory; the derived streams (fees, durations) come from the interface defaults. */
internal class FakeTrades : TradeLocalDataSource {
    val trades = MutableStateFlow<List<Trade>>(emptyList())
    override fun observeOpenTrades(): Flow<List<Trade>> = trades.map { all -> all.filter { it.isOpen } }
    override fun observeClosedTrades(): Flow<List<Trade>> = trades.map { all -> all.filter { !it.isOpen } }
    override suspend fun saveTrades(trades: List<Trade>) { this.trades.value += trades }
    override suspend fun saveFills(fills: List<Fill>) = Unit
    val fills = MutableStateFlow<List<Fill>>(emptyList())
    override fun observeFills(open: Boolean): Flow<List<Fill>> = fills
    override suspend fun getRecentFillsForBot(botId: Long, limit: Int): List<Fill> = emptyList()
    override suspend fun deleteFillsByBotId(botId: Long) = Unit
    override suspend fun deleteFillsForTrade(botId: Long, tradeId: Int) = Unit
    override suspend fun getClosedTradeCountForBot(botId: Long) = 0
    override suspend fun getMaxTradeIdForBot(botId: Long): Int? = null
    override suspend fun getTrade(botId: Long, tradeId: Int): Trade? = null
    override suspend fun getFillsForTrade(botId: Long, tradeId: Int): List<Fill> = emptyList()
    override suspend fun getTradesByBotAndPair(botId: Long, pair: String): List<Trade> = emptyList()
    override suspend fun getClosedTradesPaged(botId: Long, limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun getClosedTradesAllBotsPaged(limit: Int, offset: Int): List<Trade> = emptyList()
    override suspend fun countClosedTradesAllBots() = 0
    override suspend fun getOpenTradeIdsForBot(botId: Long): Set<Int> = emptySet()
    override suspend fun pruneStaleOpenTrades(botId: Long, keepTradeIds: Set<Int>) = Unit
}

/** The stats cache in memory, by (bot, kind name). */
internal class FakeStatsCache : BotStatsCacheLocalDataSource {
    val store = MutableStateFlow<Map<Pair<Long, String>, Cached<Any>>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    private fun <T> observe(botId: Long, kind: String): Flow<Cached<T>?> =
        store.map { it[botId to kind] as Cached<T>? }

    private fun put(botId: Long, kind: String, value: Any, at: Long) {
        store.value = store.value + ((botId to kind) to Cached(value, at))
    }

    override fun observeGeneralInfo(botId: Long) = observe<BotGeneralInfoSnapshot>(botId, "general")
    override fun observeBalance(botId: Long) = observe<BalanceInfo>(botId, "balance")
    override fun observeWalletHistory(botId: Long) = observe<WalletHistory>(botId, "wallet")
    override fun observePerformance(botId: Long) = observe<PerformanceStats>(botId, "performance")
    override fun observePairlist(botId: Long) = observe<PairlistInfo>(botId, "pairlist")
    override fun observePairLocks(botId: Long) = observe<List<PairLock>>(botId, "locks")
    override fun observeStrategyParameters(botId: Long) = observe<StrategyParameters>(botId, "params")
    override fun observeTotalStake(botId: Long) = observe<TotalStake>(botId, "stake")
    override fun observeStatus(botId: Long) = observe<BotStatus>(botId, "status")
    override suspend fun saveGeneralInfo(botId: Long, value: BotGeneralInfoSnapshot, fetchedAtMs: Long) = put(botId, "general", value, fetchedAtMs)
    override suspend fun saveBalance(botId: Long, value: BalanceInfo, fetchedAtMs: Long) = put(botId, "balance", value, fetchedAtMs)
    override suspend fun saveWalletHistory(botId: Long, value: WalletHistory, fetchedAtMs: Long) = put(botId, "wallet", value, fetchedAtMs)
    override suspend fun savePerformance(botId: Long, value: PerformanceStats, fetchedAtMs: Long) = put(botId, "performance", value, fetchedAtMs)
    override suspend fun savePairlist(botId: Long, value: PairlistInfo, fetchedAtMs: Long) = put(botId, "pairlist", value, fetchedAtMs)
    override suspend fun savePairLocks(botId: Long, value: List<PairLock>, fetchedAtMs: Long) = put(botId, "locks", value, fetchedAtMs)
    override suspend fun saveStrategyParameters(botId: Long, value: StrategyParameters, fetchedAtMs: Long) = put(botId, "params", value, fetchedAtMs)
    override suspend fun saveTotalStake(botId: Long, value: TotalStake, fetchedAtMs: Long) = put(botId, "stake", value, fetchedAtMs)
    override suspend fun saveStatus(botId: Long, value: BotStatus, fetchedAtMs: Long) = put(botId, "status", value, fetchedAtMs)
    override suspend fun deleteAllForBot(botId: Long) {
        store.value = store.value.filterKeys { it.first != botId }
    }
}

/** A bot server that answers nothing: a test that needs an answer overrides that call. */
internal class NoRemote : BotStatsRemoteDataSource {
    override suspend fun testConnection(url: String, username: String, password: String) = error("unused")
    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo = error("unused")
    override suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats = error("unused")
    override suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo = error("unused")
    override suspend fun fetchWalletHistory(bot: Bot): WalletHistory = error("unused")
    override suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo = error("unused")
    override suspend fun fetchPairLocks(bot: Bot): List<PairLock> = error("unused")
    override suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock> = error("unused")
    override suspend fun fetchLogs(bot: Bot, limit: Int): List<LogEntry> = error("unused")
    override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int): CandleResult = error("unused")
    override suspend fun fetchPlotConfig(bot: Bot): PlotConfig? = error("unused")
    override suspend fun fetchHealth(bot: Bot): BotHealth = error("unused")
}

/**
 * Everything a Stats page is built from: the bots, the cache, the cached trades, the settings and
 * a real [SyncEngine] whose fetchers save what the test put in [balances], [performances] and so
 * on for the bot (or throw "Couldn't reach <bot>" for a bot in [failing]). [fetched] logs each
 * fetch as (kind, bot id).
 */
internal class StatsRig(testScope: TestScope, bots: List<Bot>) {
    val botSource = FakeBots(bots)
    val cache = FakeStatsCache()
    val trades = FakeTrades()
    val settings = FakeSettings()

    val balances = mutableMapOf<Long, BalanceInfo>()
    val performances = mutableMapOf<Long, PerformanceStats>()
    val generals = mutableMapOf<Long, BotGeneralInfoSnapshot>()
    val wallets = mutableMapOf<Long, WalletHistory>()
    val stakes = mutableMapOf<Long, TotalStake>()
    val params = mutableMapOf<Long, StrategyParameters>()
    val closedTrades = mutableMapOf<Long, List<Trade>>()
    val openTrades = mutableMapOf<Long, List<Trade>>()
    val pairlists = mutableMapOf<Long, PairlistInfo>()

    val failing = mutableSetOf<Long>()
    val fetched = mutableListOf<Pair<SyncKind, Long>>()

    fun fetchesOf(kind: SyncKind) = fetched.filter { it.first == kind }.map { it.second }

    private fun <T> saving(kind: SyncKind, source: Map<Long, T>, save: suspend (Long, T, Long) -> Unit) =
        kind to KindFetcher { bot, now ->
            fetched += kind to bot.id
            if (bot.id in failing) error("Couldn't reach ${bot.name}")
            source[bot.id]?.let { save(bot.id, it, now) }
        }

    val engine = SyncEngine(
        lifecycle = MutableAppLifecycle(true),
        bots = botSource,
        fetchers = mapOf(
            saving(SyncKind.Balance, balances, cache::saveBalance),
            saving(SyncKind.Performance, performances, cache::savePerformance),
            saving(SyncKind.General, generals, cache::saveGeneralInfo),
            saving(SyncKind.WalletHistory, wallets, cache::saveWalletHistory),
            saving(SyncKind.TotalStake, stakes, cache::saveTotalStake),
            saving(SyncKind.StrategyParams, params, cache::saveStrategyParameters),
            saving(SyncKind.Pairlist, pairlists, cache::savePairlist),
            saving(SyncKind.OpenTrades, openTrades) { _, trades, _ -> this.trades.saveTrades(trades) },
            saving(SyncKind.ClosedTrades, closedTrades) { _, trades, _ -> this.trades.saveTrades(trades) },
        ),
        events = NoBotEvents,
        scope = testScope.backgroundScope,
        floors = emptyMap(),
        clock = { testScope.testScheduler.currentTime },
    )
}
