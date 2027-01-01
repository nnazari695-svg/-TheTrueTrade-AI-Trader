package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.backtest.BacktestKey
import com.codeskraps.freqdroid.domain.backtest.BacktestResults
import com.codeskraps.freqdroid.domain.backtest.Compared
import com.codeskraps.freqdroid.domain.backtest.ComparedFigures
import com.codeskraps.freqdroid.domain.backtest.coverTheSameDays
import com.codeskraps.freqdroid.domain.backtest.over
import com.codeskraps.freqdroid.domain.backtest.sharedDays
import com.codeskraps.freqdroid.domain.backtest.StrategyPrint
import com.codeskraps.freqdroid.domain.backtest.TradeMatch
import com.codeskraps.freqdroid.domain.backtest.matchTrades
import com.codeskraps.freqdroid.domain.backtest.print
import com.codeskraps.freqdroid.domain.datasource.BacktestDataSource
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.toDomain
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.common.navigation.MAX_COMPARED
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

/**
 * One side of the comparison.
 *
 * @property key the backtest, or null for a bot ([bot]).
 * @property run what the server's list says of the backtest (its notes, when it ran); null until it's known.
 * @property figures null while it's fetched, and with an [error].
 */
internal data class CompareColumn(
    val key: BacktestKey? = null,
    val bot: Bot? = null,
    val strategy: String = "",
    val run: BacktestRun? = null,
    val timeframe: String = "",
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val figures: ComparedFigures? = null,
    val report: BacktestReport? = null,
    val settings: List<BacktestSetting>? = null,
    /** Its strategy's code and parameters; null while they're asked. */
    val ran: ColumnStrategy? = null,
    val error: String? = null
)

/** The trades of the backtest in column [run] beside the real ones of the bot in column [bot]. */
internal class ColumnMatch(val run: Int, val bot: Int, val trades: TradeMatch)

/**
 * @property matches a backtest and a bot each, that trade the same strategy.
 * @property opening which backtest is being fetched (1 is the first); null once all have been.
 * @property days the days compared; null when every column shows all of its own.
 * @property canChoose whether the columns cover different dates and share some: [days] or everything.
 * @property nothingShared they cover different dates and have none in common.
 */
internal data class CompareState(
    val columns: List<CompareColumn> = emptyList(),
    val opening: Int? = 1,
    val days: PeriodWindow? = null,
    val canChoose: Boolean = false,
    val nothingShared: Boolean = false,
    val matches: List<ColumnMatch> = emptyList(),
    /** The enabled trading bots, to compare with. */
    val bots: List<Bot> = emptyList()
) {
    /**
     * The newest backtest of the strategy the one bot here trades with, to run again up to now: its column and the
     * bot's. Null without one, or with more bots.
     */
    val runAgain: Pair<CompareColumn, Bot>?
        get() {
            val of = columns.singleOrNull { it.bot != null } ?: return null
            val run = columns.filter { it.key != null && it.fromMs != null && it.strategy == of.strategy }.maxByOrNull { it.toMs ?: 0 }
            return run?.let { it to of.bot!! }
        }

    val pickedBots: Set<Long> get() = columns.mapNotNull { it.bot?.id }.toSet()
    val isFull: Boolean get() = columns.size >= MAX_COMPARED
}

/** Saved backtests side by side, and with bots' real trades. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BacktestCompareViewModel(
    private val results: BacktestResults,
    private val backtests: BacktestDataSource,
    private val bots: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val trades: TradeLocalDataSource,
    private val engine: SyncEngine,
    private val jobs: BacktestJobDataSource,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = ::currentTimeMillis
) : ViewModel() {

    /** A column and what its figures are worked out from. */
    private class Slot(val column: CompareColumn, val compared: Compared? = null, val knowsOpenTrades: Boolean = true)

    private class Runs(val slots: List<Slot> = emptyList(), val opening: Int? = 1)

    private val runs = MutableStateFlow(Runs())
    private val picked = MutableStateFlow<List<Long>>(emptyList())
    private val everything = MutableStateFlow(false)

    /** The backtests' strategies, as they're known. */
    private val ran = MutableStateFlow<Map<BacktestKey, ColumnStrategy>>(emptyMap())

    private val _state = MutableStateFlow(CompareState())
    val state: StateFlow<CompareState> = _state.asStateFlow()

    private var keys: List<BacktestKey> = emptyList()
    private var loading: Job? = null
    private var asking: Job? = null
    private var resumed = false

    /** Counts the visits: a strategy can have been changed meanwhile. */
    private val visits = MutableStateFlow(0)
    private var focuses: List<FocusHandle> = emptyList()

    /** The backtests' figures as last worked out: a bot's news every half minute needn't do them again. */
    private var worked: Map<Compared, Pair<PeriodWindow?, ComparedFigures>> = emptyMap()

    /** The same of the trades matched, by the backtest and the bot. */
    private var matched: Map<Pair<Compared, Compared>, TradeMatch?> = emptyMap()

    init {
        val enabled = bots.observeBots().map { all -> all.filter { it.isEnabled } }.distinctUntilChanged()
        val botSlots = combine(enabled, picked) { all, ids -> ids.mapNotNull { id -> all.firstOrNull { it.id == id } } }
            .distinctUntilChanged()
            .flatMapLatest { shown -> if (shown.isEmpty()) flowOf(emptyList()) else combine(shown.map(::slotOf)) { it.toList() } }
        viewModelScope.launch {
            combine(runs, botSlots, everything, enabled, ran) { runs, botSlots, everything, enabled, ran ->
                Inputs(runs, botSlots, everything, enabled, ran)
            }.mapLatest { withContext(worker) { stateOf(it) } }.collect { _state.value = it }
        }
    }

    private class Inputs(val runs: Runs, val bots: List<Slot>, val everything: Boolean, val enabled: List<Bot>, val ran: Map<BacktestKey, ColumnStrategy>)

    /**
     * Compares [keys], with [botId]'s real trades to begin with; does nothing when they're compared already, so the
     * screen can ask on every visit.
     */
    fun open(keys: List<BacktestKey>, botId: Long? = null) {
        val wanted = keys.distinct().take(MAX_COMPARED)
        if (this.keys == wanted) return
        this.keys = wanted
        if (botId != null && wanted.size < MAX_COMPARED) {
            picked.value = listOf(botId)
            if (resumed) focus()
        }
        load()
    }

    /** Fetches the backtests that couldn't be had. */
    fun retry() = load()

    /** Adds or takes away a bot's real trades. */
    fun toggleBot(id: Long) {
        // One disabled or deleted since has no column, so it takes no place either.
        val there = _state.value.bots.map { it.id }
        picked.update { all ->
            val ids = all.filter { it in there }
            when {
                id in ids -> ids - id
                keys.size + ids.size >= MAX_COMPARED -> ids
                else -> ids + id
            }
        }
        if (resumed) focus()
    }

    /** All of each instead of the days they share. */
    fun showEverything(value: Boolean) {
        everything.value = value
    }

    fun startAutoSync() {
        resumed = true
        visits.update { it + 1 }
        if (keys.isNotEmpty() && asking?.isActive != true) askStrategies()
        focus()
    }

    fun stopAutoSync() {
        resumed = false
        release()
    }

    override fun onCleared() = release()

    private fun focus() {
        release()
        val ids = picked.value.toSet()
        // The closed trades sync by themselves, for every enabled bot.
        if (ids.isNotEmpty()) focuses = listOf(SyncKind.General, SyncKind.Balance, SyncKind.OpenTrades).map { engine.focus(it, ids, SYNC_EVERY) }
    }

    private fun release() {
        focuses.forEach { it.release() }
        focuses = emptyList()
    }

    private fun load() {
        loading?.cancel()
        askStrategies()
        val had = runs.value.slots.filter { it.compared != null }.associateBy { it.column.key }
        loading = viewModelScope.launch {
            val slots = keys.map { had[it] ?: Slot(CompareColumn(key = it, strategy = it.strategy)) }.toMutableList()
            // One at a time: each can be tens of MB until its trades are all that's kept of it.
            keys.forEachIndexed { i, key ->
                if (slots[i].compared != null) return@forEachIndexed
                runs.value = Runs(slots.toList(), opening = i + 1)
                slots[i] = open(key)
            }
            runs.value = Runs(slots.toList(), opening = null)
            name(slots)
        }
    }

    /** What each backtest ran with, as kept when it was started here; else what the server has under that name now. */
    private fun askStrategies() {
        asking?.cancel()
        val kept = keys.mapNotNull { key -> results.printOf(key)?.let { key to ColumnStrategy(it, asItRan = true) } }.toMap()
        // What was known stays until it's answered again.
        ran.update { it.filterKeys { key -> key in keys } + kept }
        asking = viewModelScope.launch {
            (keys - kept.keys).groupBy { it.serverId to it.strategy }.forEach { (of, same) ->
                val (serverId, name) = of
                val print = bots.getBotById(serverId)?.let { printOf(it, name) }
                ran.update { all -> all + same.associateWith { ColumnStrategy(print ?: all[it]?.print, asItRan = false) } }
            }
        }
    }

    private suspend fun printOf(server: Bot, strategy: String): StrategyPrint? = try {
        jobs.strategy(server, strategy).print()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // A browser says a cancelled request failed.
        currentCoroutineContext().ensureActive()
        null
    }

    /**
     * What [bot] runs, asked again on every visit and once it answers after it didn't: a restart with an edited file
     * shows in nothing else it says. The last answer stays meanwhile.
     */
    private fun strategyOf(bot: Bot): Flow<ColumnStrategy?> = combine(
        cache.observeGeneralInfo(bot.id).map { it?.value?.let { info -> info.strategy } }.distinctUntilChanged(),
        engine.status.map { it[SyncKey(SyncKind.General, bot.id)]?.lastError != null }.distinctUntilChanged(),
        visits
    ) { strategy, failing, _ -> strategy to failing }.let { asked ->
        var known: StrategyPrint? = null
        asked.flatMapLatest { (strategy, failing) ->
            flow {
                if (known?.strategy != strategy) known = null
                known?.let { emit(ColumnStrategy(it, asItRan = true)) }
                when {
                    strategy == null -> emit(null)
                    failing || strategy.isBlank() -> if (known == null) emit(ColumnStrategy(null, asItRan = true))
                    else -> {
                        if (known == null) emit(null)
                        printOf(bot, strategy)?.let { known = it }
                        emit(ColumnStrategy(known, asItRan = true))
                    }
                }
            }
        }
    }

    private suspend fun open(key: BacktestKey): Slot = try {
        val result = results.result(key)
        val compared = withContext(worker) {
            Compared(result.info.toDomain(NoBot), result.trades, result.balance.startingCapital, result.fromMs, result.toMs)
        }
        Slot(
            CompareColumn(
                key = key, strategy = key.strategy, timeframe = result.info.timeframe,
                fromMs = result.fromMs, toMs = result.toMs, report = result.report, settings = result.settings
            ),
            compared
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // Throwable: as when one is opened, it can be too big for the device.
        Slot(CompareColumn(key = key, strategy = key.strategy, error = messageOf(e)))
    }

    /** The runs' notes and when they ran, which only the servers' lists have; without them the strategy and dates do. */
    private suspend fun name(slots: List<Slot>) {
        val lists = keys.map { it.serverId }.distinct().associateWith { id ->
            try {
                bots.getBotById(id)?.let { backtests.runs(it) }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        val named = slots.map { slot ->
            val key = slot.column.key ?: return@map slot
            val run = lists[key.serverId]?.firstOrNull { it.filename == key.filename && it.strategy == key.strategy }
            if (run == null) slot else Slot(slot.column.copy(run = run), slot.compared)
        }
        runs.value = Runs(named, opening = null)
    }

    private fun slotOf(bot: Bot): Flow<Slot> = combine(
        cache.observeGeneralInfo(bot.id).map { it?.value }.distinctUntilChanged(),
        cache.observeBalance(bot.id).map { it?.value }.distinctUntilChanged(),
        combine(
            trades.observeClosedTrades().map { all -> all.filter { it.botId == bot.id } }.distinctUntilChanged(),
            // Their price moves every few seconds, and isn't shown.
            trades.observeOpenTrades().map { all -> all.filter { it.botId == bot.id && !it.isPendingEntry } }
                .distinctUntilChangedBy { all -> all.map { it.tradeId to it.openRate } }
        ) { closed, open -> closed to open },
        engine.status.map { status ->
            NEEDED.map { kind ->
                val last = status[SyncKey(kind, bot.id)]
                when {
                    last?.lastAttemptMs == null -> Fetch.NOT_YET
                    last.lastError != null -> Fetch.FAILED
                    else -> Fetch.DONE
                }
            } to (status[SyncKey(SyncKind.OpenTrades, bot.id)]?.lastSuccessMs != null)
        }.distinctUntilChanged(),
        strategyOf(bot)
    ) { snapshot, balance, (closed, open), (fetches, gotOpen), ran ->
        val (infoFetch, balanceFetch, tradesFetch) = fetches
        val info = snapshot?.toDomain(bot)
        when {
            info == null && infoFetch != Fetch.NOT_YET -> Slot(CompareColumn(bot = bot, error = "Couldn't reach this bot."))
            info == null || (balance == null && balanceFetch == Fetch.NOT_YET) -> Slot(CompareColumn(bot = bot))
            // The web starts with no trades after every reload, and they come a page at a time. Some of
            // them would read as all the bot made. One short after a good fetch has only just closed.
            closed.size < info.closedTradeCount && tradesFetch == Fetch.NOT_YET -> Slot(CompareColumn(bot = bot))
            closed.size < info.closedTradeCount && tradesFetch == Fetch.FAILED ->
                Slot(CompareColumn(bot = bot, error = "Couldn't get all of this bot's trades."))
            else -> Slot(
                CompareColumn(bot = bot, strategy = info.strategy, timeframe = info.timeframe, settings = botSettings(info), ran = ran),
                comparedOf(info, balance, closed, open),
                // Until then what it holds would look like trades only the backtest made.
                knowsOpenTrades = gotOpen || open.isNotEmpty()
            )
        }
    }

    private fun comparedOf(info: BotGeneralInfo, balance: BalanceInfo?, closed: List<Trade>, open: List<Trade>): Compared {
        val now = now()
        val started = listOfNotNull(tradeTimeMs(info.botStartDate), closed.mapNotNull { tradeTimeMs(it.openDate) }.minOrNull())
        // One that has just closed can be in both for a moment.
        val ids = closed.mapTo(HashSet()) { it.tradeId }
        return Compared(info, closed + open.filter { it.tradeId !in ids }, startingBalance(info, balance), started.minOrNull() ?: now, now)
    }

    private fun stateOf(inputs: Inputs): CompareState {
        val slots = inputs.runs.slots.map { slot -> Slot(slot.column.copy(ran = inputs.ran[slot.column.key]), slot.compared) } + inputs.bots
        val ready = slots.mapNotNull { it.compared }
        val shared = ready.sharedDays()
        val differ = !ready.coverTheSameDays()
        val days = shared.takeIf { differ && !inputs.everything }
        val before = worked
        val figures = ready.associateWith { compared ->
            before[compared]?.takeIf { it.first == days } ?: (days to compared.over(days))
        }
        worked = figures
        return CompareState(
            columns = slots.map { slot ->
                val compared = slot.compared ?: return@map slot.column
                slot.column.copy(
                    figures = figures.getValue(compared).second, fromMs = compared.fromMs, toMs = compared.toMs,
                    // Of the whole run only.
                    report = slot.column.report.takeIf { days == null }
                )
            },
            opening = inputs.runs.opening,
            days = days,
            canChoose = differ && shared != null,
            nothingShared = differ && shared == null,
            matches = matchesOf(slots),
            bots = inputs.enabled
        )
    }

    private fun matchesOf(slots: List<Slot>): List<ColumnMatch> {
        val before = matched
        val now = mutableMapOf<Pair<Compared, Compared>, TradeMatch?>()
        val matches = slots.flatMapIndexed { b, bot ->
            if (bot.column.bot == null || bot.compared == null || !bot.knowsOpenTrades) return@flatMapIndexed emptyList()
            slots.mapIndexedNotNull { r, run ->
                if (run.column.key == null || run.compared == null || run.column.strategy != bot.column.strategy) return@mapIndexedNotNull null
                val of = run.compared to bot.compared
                now.getOrPut(of) { if (of in before) before[of] else matchTrades(run.compared, bot.compared) }?.let { ColumnMatch(r, b, it) }
            }
        }
        matched = now
        return matches
    }

    /** How the last fetch of something of a bot's went. */
    private enum class Fetch { NOT_YET, FAILED, DONE }

    private companion object {
        val SYNC_EVERY = 30.seconds
        val NEEDED = listOf(SyncKind.General, SyncKind.Balance, SyncKind.ClosedTrades)
        val NoBot = Bot(id = BACKTEST_BOT_ID, name = "", apiUrl = "", username = "", password = "")
    }
}

/** What the bot started with; worked out from its profit when it doesn't say; 0 when that can't be. */
internal fun startingBalance(info: BotGeneralInfo, balance: BalanceInfo?): Double =
    balance?.startingCapital?.takeIf { it > 0.0 }
        ?: info.takeIf { it.profitClosedRatio != 0.0 }?.let { it.profitClosedCoin / it.profitClosedRatio }?.takeIf { it.isFinite() && it > 0.0 }
        ?: 0.0
