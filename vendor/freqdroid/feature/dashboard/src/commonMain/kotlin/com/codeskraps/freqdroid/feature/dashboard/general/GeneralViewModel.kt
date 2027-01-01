package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.viewstate.getEnum
import com.codeskraps.freqdroid.domain.viewstate.putEnum
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.model.toSnapshot
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.TradeDurationStat
import com.codeskraps.freqdroid.domain.model.TradeFeeTotal
import com.codeskraps.freqdroid.domain.model.TradeOutcome
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeStreaks
import com.codeskraps.freqdroid.domain.model.closedTradeFees
import com.codeskraps.freqdroid.domain.model.tradeStreaks
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.DayStats
import com.codeskraps.freqdroid.domain.model.DurationRange
import com.codeskraps.freqdroid.domain.model.PairResult
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.bestAndWorstTrade
import com.codeskraps.freqdroid.domain.model.dayStats
import com.codeskraps.freqdroid.domain.model.durationRange
import com.codeskraps.freqdroid.domain.model.worstPair
import com.codeskraps.freqdroid.domain.model.durationStatsOf
import com.codeskraps.freqdroid.domain.model.feeTotalsOf
import com.codeskraps.freqdroid.domain.model.inPeriod
import com.codeskraps.freqdroid.domain.model.periodProfitStats
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SYNC_INTERVAL_MS = 30_000L

// Parameters only change when the bot restarts or reloads its config, which the engine refreshes
// them on (a StateChanged event); this is the most it waits without one.
private const val STRATEGY_PARAMS_INTERVAL_MS = 30 * 60_000L

data class AggregatedStats(
    // summed coin values
    val profitClosedCoin: Double = 0.0,
    val profitAllCoin: Double = 0.0,
    val tradingVolume: Double = 0.0,
    val maxDrawdownAbs: Double = 0.0,
    val currentDrawdownAbs: Double = 0.0,
    // summed counts
    val tradeCount: Int = 0,
    val closedTradeCount: Int = 0,
    val winningTrades: Int = 0,
    val losingTrades: Int = 0,
    // weighted-average ratios
    val profitClosedRatioMean: Double = 0.0,
    val profitAllRatioMean: Double = 0.0,
    val profitAllRatioSum: Double = 0.0,
    // derived
    val winrate: Double = 0.0,
    // worst across bots
    val maxDrawdownPct: Double = 0.0,
    val currentDrawdownPct: Double = 0.0,
    // earliest / latest dates
    val botStartDate: String = "",
    val firstTradeDate: String = "",
    val latestTradeDate: String = "",
    // best pair by profit across all bots
    val bestPair: String = "",
    val bestPairProfit: Double = 0.0,
    // shared currency label
    val stakeCurrency: String = ""
)

data class GeneralState(
    val botInfos: List<Pair<Bot, BotGeneralInfo>> = emptyList(),
    val aggregated: AggregatedStats = AggregatedStats(),
    val directionFilter: TradeDirection = TradeDirection.ALL,
    /** Fees and funding from the cached trades; FreqTrade's /profit has no totals for them. */
    val feeTotals: List<TradeFeeTotal> = emptyList(),
    val durationStats: List<TradeDurationStat> = emptyList(),
    /** Each bot's strategy parameters, by bot id; missing until the first fetch. */
    val strategyParams: Map<Long, StrategyParameters> = emptyMap(),
    /** Each bot's balance, by bot id, for its starting capital; missing until the first fetch. */
    val balances: Map<Long, BalanceInfo> = emptyMap(),
    /** Each bot's cached closed trades, for the streaks and the fees' share of gross. */
    val closedTrades: Map<Long, List<Trade>> = emptyMap(),
    /**
     * When the Stats period starts ("yyyy-MM-dd HH:mm:ss", UTC); null for All. The Summary's
     * "Trading for" and the ratings go by it.
     */
    val periodFrom: String? = null,
    /** When it ends, epoch ms; null for All and for one that runs to now. */
    val periodToMs: Long? = null,
    /**
     * [balances] for Invested vs return: for a period, each bot's starting balance plus what
     * closed before it, what the period's return is on.
     */
    val investedBalances: Map<Long, BalanceInfo> = emptyMap(),
    /** "Compare with the period before" is on (the period sheet). */
    val compareOn: Boolean = false,
    /** The same figures for the period before, while [compareOn] with a period; null otherwise. */
    val comparison: Comparison? = null,
    val isLoading: Boolean = true,
    val error: String? = null
)

/**
 * The Summary's figures for the stretch before the Stats period ([StatsPeriod.previousWindow]),
 * the changes it shows are from.
 */
data class Comparison(
    val window: PeriodWindow,
    val botInfos: List<Pair<Bot, BotGeneralInfo>>,
    /** When the bots in view first opened a trade, when that's after [window] starts: it covers less. */
    val firstTradeMs: Long? = null
)

class GeneralViewModel(
    botLocalDataSource: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val settings: SettingsLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource,
    engine: SyncEngine,
    /** A backtest's days (epoch ms): its yearly ratios count all of them, traded or not. Null for bots. */
    private val run: LongRange? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        GeneralState(
            directionFilter = settings.getEnum(ViewStateKeys.STATS_SUMMARY_DIRECTION, TradeDirection.ALL)
        )
    )
    val state: StateFlow<GeneralState> = _state.asStateFlow()


    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.General, SYNC_INTERVAL_MS,
        observe = cache::observeGeneralInfo
    )

    private val strategySync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.StrategyParams, STRATEGY_PARAMS_INTERVAL_MS,
        observe = cache::observeStrategyParameters
    )

    private val balanceSync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.Balance, SYNC_INTERVAL_MS,
        observe = cache::observeBalance
    )

    init {
        viewModelScope.launch {
            balanceSync.state.collect { stats ->
                _state.update { s -> s.copy(balances = stats.perBot.associate { (bot, balance) -> bot.id to balance }) }
            }
        }
    }

    init {
        viewModelScope.launch {
            strategySync.state.collect { stats ->
                _state.update { s ->
                    s.copy(strategyParams = stats.perBot.associate { (bot, params) -> bot.id to params })
                }
            }
        }
    }

    /** The Stats period; [StatsPeriod.All] shows each bot's own `/profit`. */
    private val period = MutableStateFlow<StatsPeriod>(StatsPeriod.All)
    private val compare = MutableStateFlow(false)

    private val allTrades = combine(tradeLocalDataSource.observeOpenTrades(), tradeLocalDataSource.observeClosedTrades()) { open, closed ->
        open + closed
    }

    private val allFills = combine(tradeLocalDataSource.observeFills(open = true), tradeLocalDataSource.observeFills(open = false)) { open, closed ->
        open + closed
    }

    init {
        viewModelScope.launch {
            val periodAndCompare = combine(period, compare) { p, c -> p to c }
            combine(sync.state, periodAndCompare, allTrades, allFills, balanceSync.state) { stats, (period, compareOn), trades, fills, balances ->
                val now = currentTimeMillis()
                val window = period.window(now)
                val tradesByBot = trades.groupBy { it.botId }
                fun over(window: PeriodWindow?) = stats.perBot.map { (bot, snapshot) ->
                    val info = snapshot.toDomain(bot)
                    bot to if (window == null) info else periodProfitStats(
                        info = info,
                        window = window,
                        trades = tradesByBot[bot.id].orEmpty(),
                        fills = fills.filter { it.botId == bot.id },
                        startingBalance = balances.perBot.firstOrNull { (b, _) -> b.id == bot.id }?.second?.startingCapital ?: 0.0,
                        span = run?.within(window)
                    )
                }
                val results = over(window)
                val comparison = if (!compareOn) null else period.previousWindow(now)?.let { before ->
                    val first = stats.perBot.flatMap { (bot, _) -> tradesByBot[bot.id].orEmpty() }
                        .mapNotNull { tradeTimeMs(it.openDate) }.minOrNull()
                    Comparison(before, over(before), first?.takeIf { it > before.fromMs })
                }
                // The cached trades the period keeps, for the fees, durations, streaks and gross.
                val shown = trades.inPeriod(period, now)
                val balanceByBot = balances.perBot.associate { (bot, balance) -> bot.id to balance }
                val invested = if (window == null) balanceByBot else balanceByBot.mapValues { (botId, balance) ->
                    val before = tradesByBot[botId].orEmpty().sumOf { t ->
                        val close = t.closeDate?.let { tradeTimeMs(it) }
                        if (!t.isOpen && close != null && close < window.fromMs) t.profitAbs else 0.0
                    }
                    balance.copy(startingCapital = balance.startingCapital + before)
                }
                PeriodView(results, stats.isLoading, stats.error, shown, window?.fromMs?.let(::utcDate), window?.toMs, invested, compareOn, comparison)
            }.collect { view ->
                _state.update {
                    it.copy(
                        botInfos = view.results,
                        aggregated = aggregate(view.results.map { (_, info) -> info }),
                        feeTotals = feeTotalsOf(view.trades),
                        durationStats = durationStatsOf(view.trades.filter { t -> !t.isOpen }),
                        closedTrades = view.trades.filter { t -> !t.isOpen }.groupBy { t -> t.botId },
                        periodFrom = view.periodFrom,
                        periodToMs = view.periodToMs,
                        investedBalances = view.investedBalances,
                        compareOn = view.compareOn,
                        comparison = view.comparison,
                        isLoading = view.isLoading,
                        error = view.error
                    )
                }
            }
        }
    }

    private class PeriodView(
        val results: List<Pair<Bot, BotGeneralInfo>>,
        val isLoading: Boolean,
        val error: String?,
        val trades: List<Trade>,
        val periodFrom: String?,
        val periodToMs: Long?,
        val investedBalances: Map<Long, BalanceInfo>,
        val compareOn: Boolean,
        val comparison: Comparison?
    )

    fun setPeriod(value: StatsPeriod) {
        period.value = value
    }

    /** "Compare with the period before": the Summary then shows what changed since it. */
    fun setCompare(value: Boolean) {
        compare.value = value
    }

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    fun setScope(botId: Long?) {
        sync.setScope(botId)
        strategySync.setScope(botId)
        balanceSync.setScope(botId)
    }

    fun setDirectionFilter(direction: TradeDirection) {
        settings.putEnum(ViewStateKeys.STATS_SUMMARY_DIRECTION, direction)
        _state.update { it.copy(directionFilter = direction) }
    }

    fun startAutoSync() {
        sync.start()
        strategySync.start()
        balanceSync.start()
    }

    fun stopAutoSync() {
        sync.stop()
        strategySync.stop()
        balanceSync.stop()
    }
}

internal fun aggregate(infos: List<BotGeneralInfo>): AggregatedStats {
    val totalTrades = infos.sumOf { it.tradeCount }
    val totalWin    = infos.sumOf { it.winningTrades }
    val totalLoss   = infos.sumOf { it.losingTrades }
    val bestEntry   = botWithBestPair(infos)

    return AggregatedStats(
        profitClosedCoin     = infos.sumOf { it.profitClosedCoin },
        profitAllCoin        = infos.sumOf { it.profitAllCoin },
        tradingVolume        = infos.sumOf { it.tradingVolume },
        maxDrawdownAbs       = infos.sumOf { it.maxDrawdownAbs },
        currentDrawdownAbs   = infos.sumOf { it.currentDrawdownAbs },
        tradeCount           = totalTrades,
        closedTradeCount     = infos.sumOf { it.closedTradeCount },
        winningTrades        = totalWin,
        losingTrades         = totalLoss,
        profitClosedRatioMean = if (totalTrades > 0)
            infos.sumOf { it.profitClosedRatioMean * it.tradeCount } / totalTrades else 0.0,
        profitAllRatioMean   = if (totalTrades > 0)
            infos.sumOf { it.profitAllRatioMean * it.tradeCount } / totalTrades else 0.0,
        profitAllRatioSum    = infos.sumOf { it.profitAllRatioSum },
        winrate              = if (totalWin + totalLoss > 0)
            totalWin.toDouble() / (totalWin + totalLoss) else 0.0,
        maxDrawdownPct       = infos.maxOfOrNull { it.maxDrawdownPct } ?: 0.0,
        currentDrawdownPct   = infos.maxOfOrNull { it.currentDrawdownPct } ?: 0.0,
        botStartDate         = infos.filter { it.botStartDate.isNotBlank() }
            .minByOrNull { it.botStartDate }?.botStartDate ?: "",
        firstTradeDate       = infos.filter { it.firstTradeDate.isNotBlank() }
            .minByOrNull { it.firstTradeDate }?.firstTradeDate ?: "",
        latestTradeDate      = infos.filter { it.latestTradeDate.isNotBlank() }
            .maxByOrNull { it.latestTradeDate }?.latestTradeDate ?: "",
        bestPair             = bestEntry?.bestPair ?: "",
        bestPairProfit       = bestEntry?.bestPairProfit ?: 0.0,
        stakeCurrency        = infos.firstOrNull()?.stakeCurrency ?: ""
    )
}

/**
 * The average time [bots]' closed trades in [direction] stayed open, in ms, for each outcome
 * that has any (FreqTrade's `/stats` durations, from the cached trades).
 */
internal fun averageDurations(
    stats: List<TradeDurationStat>,
    bots: Set<Long>,
    direction: TradeDirection
): Map<TradeOutcome, Long> {
    val inScope = stats.filter { s ->
        s.botId in bots && when (direction) {
            TradeDirection.ALL -> true
            TradeDirection.LONG -> !s.isShort
            TradeDirection.SHORT -> s.isShort
        }
    }
    return TradeOutcome.entries.mapNotNull { outcome ->
        val of = inScope.filter { it.outcome == outcome }
        val n = of.sumOf { it.count }
        if (n == 0) null else outcome to (of.sumOf { it.totalSeconds } * 1000 / n).toLong()
    }.toMap()
}

/** Fees paid and funding for [bots] in [direction], each totalled per currency. */
internal data class FeeSummary(
    val fees: List<CurrencyAmount> = emptyList(),
    val funding: List<CurrencyAmount> = emptyList()
)

/**
 * [totals] for [bots] (each with its stake currency) in [direction]. A fee with no currency
 * counts in its bot's stake currency, and funding is always in it. Fees in another currency
 * (the base coin, BNB) stay apart: converting them would need prices FreqTrade doesn't give.
 */
internal fun feeSummary(
    totals: List<TradeFeeTotal>,
    bots: List<Pair<Long, String>>,
    direction: TradeDirection
): FeeSummary {
    val stakeByBot = bots.toMap()
    val fees = LinkedHashMap<String, Double>()
    val funding = LinkedHashMap<String, Double>()
    totals.forEach { t ->
        val stake = stakeByBot[t.botId] ?: return@forEach
        val inDirection = when (direction) {
            TradeDirection.ALL -> true
            TradeDirection.LONG -> !t.isShort
            TradeDirection.SHORT -> t.isShort
        }
        if (!inDirection) return@forEach
        when (t.kind) {
            TradeFeeTotal.Kind.FEE -> {
                val currency = t.currency?.takeIf { it.isNotBlank() } ?: stake
                fees[currency] = (fees[currency] ?: 0.0) + t.amount
            }
            TradeFeeTotal.Kind.FUNDING -> funding[stake] = (funding[stake] ?: 0.0) + t.amount
        }
    }
    return FeeSummary(
        fees = fees.map { (c, a) -> CurrencyAmount(c, a) },
        funding = funding.map { (c, a) -> CurrencyAmount(c, a) }
    )
}

/** The streaks, gross profit and loss, and the fees' share of the gross profit for the Summary's Trades and Costs cards. */
internal data class ClosedTradeRuns(
    /** Null with no closed trade in view. */
    val streaks: TradeStreaks? = null,
    /** Fees over the profit before them, in percent; null when it can't be said (see [closedTradeRuns]). */
    val feeShareOfGross: Double? = null,
    /** One per stake currency, in the bots' order; empty with no closed trade in view. */
    val gross: List<GrossTotal> = emptyList(),
    /** The bots' one stake currency; null with several, when amounts can't be added up. */
    val currency: String? = null,
    /** The days, as FreqTrade's backtest report counts them; null with no closed trade. */
    val days: DayStats? = null,
    val durations: DurationRange? = null,
    /** With one stake currency and two pairs or more. */
    val worstPair: PairResult? = null,
    /** The trades that made the most and the least; by profit ratio with several stake currencies. */
    val bestAndWorst: Pair<Trade, Trade>? = null
)

/**
 * The winning trades' profit and the losing trades' loss in [currency], after fees: [loss] is 0
 * or more. A win is a profit ratio of 0 or more, as `/profit` counts it, so [wins] and [losses]
 * are the trades each adds up.
 */
internal data class GrossTotal(
    val currency: String,
    val profit: Double,
    val loss: Double,
    val wins: Int,
    val losses: Int,
    /** The average winning and losing trade's profit in percent of its own stake; null without one. */
    val avgWinPct: Double? = null,
    val avgLossPct: Double? = null
) {
    /** The profit's share of profit and loss together, 0 to 1; null when both are 0. */
    val profitShare: Double? get() = (profit + loss).takeIf { it > 0.0 }?.let { profit / it }
    val avgWin: Double? get() = if (wins > 0) profit / wins else null
    /** 0 or more, as [loss]. */
    val avgLoss: Double? get() = if (losses > 0) loss / losses else null
}

/**
 * [closedByBot]'s trades for [bots] (id, stake currency) in [direction], as one history in close
 * order: its win/loss streaks, and its fees over its profit before fees ([closedTradeFees]).
 * The share needs one stake currency across the bots, fees it can total, and a profit before
 * fees above 0. [ClosedTradeRuns.gross] is per stake currency.
 */
internal fun closedTradeRuns(
    closedByBot: Map<Long, List<Trade>>,
    bots: List<Pair<Long, String>>,
    direction: TradeDirection
): ClosedTradeRuns {
    val inDirection = bots.map { (id, currency) ->
        currency to closedByBot[id].orEmpty().filter {
            when (direction) {
                TradeDirection.ALL -> true
                TradeDirection.LONG -> !it.isShort
                TradeDirection.SHORT -> it.isShort
            }
        }
    }
    fun avgPct(of: List<Trade>) = of.takeIf { it.isNotEmpty() }?.let { all -> all.sumOf { it.profitRatio } * 100.0 / all.size }
    val trades = inDirection.flatMap { it.second }.sortedBy { it.closeDate.orEmpty() }
    if (trades.isEmpty()) return ClosedTradeRuns()
    val currency = bots.map { it.second }.distinct().singleOrNull()
    val fees = currency?.let { closedTradeFees(trades, it) }
    val gross = inDirection.groupBy({ it.first }, { it.second }).mapNotNull { (currency, lists) ->
        val (won, lost) = lists.flatten().partition { it.profitRatio >= 0.0 }
        if (won.isEmpty() && lost.isEmpty()) return@mapNotNull null
        GrossTotal(currency, won.sumOf { it.profitAbs }, 0.0 - lost.sumOf { it.profitAbs }, won.size, lost.size, avgPct(won), avgPct(lost))
    }
    return ClosedTradeRuns(
        streaks = tradeStreaks(trades),
        feeShareOfGross = fees?.takeIf { it.beforeFees > 0.0 }?.let { it.fees / it.beforeFees * 100.0 },
        gross = gross,
        currency = currency,
        days = dayStats(trades),
        durations = durationRange(trades),
        worstPair = currency?.let { worstPair(trades) },
        bestAndWorst = bestAndWorstTrade(trades, oneCurrency = currency != null)
    )
}

/** [ms] as FreqTrade writes a date: "yyyy-MM-dd HH:mm:ss", UTC. */
@OptIn(kotlin.time.ExperimentalTime::class)
internal fun utcDate(ms: Long): String =
    kotlin.time.Instant.fromEpochMilliseconds(ms).toString().take(19).replace('T', ' ')

/** The part of these days in [window]; null when none is. */
internal fun LongRange.within(window: PeriodWindow): LongRange? =
    (maxOf(first, window.fromMs)..minOf(last, window.toMs ?: last)).takeUnless { it.isEmpty() }
