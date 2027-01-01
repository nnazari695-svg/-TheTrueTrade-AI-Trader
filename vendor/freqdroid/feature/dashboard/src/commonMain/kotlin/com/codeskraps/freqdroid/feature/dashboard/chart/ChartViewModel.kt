package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.datasource.BotEventNudges
import com.codeskraps.freqdroid.domain.datasource.BotEventSource
import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.model.BotEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.NoCandlesException
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.openOrders
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.IndicatorGroup
import com.codeskraps.freqdroid.domain.model.Panel
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.columns
import com.codeskraps.freqdroid.domain.model.indicator
import com.codeskraps.freqdroid.domain.model.placeOf
import com.codeskraps.freqdroid.domain.model.updateIndicator
import com.codeskraps.freqdroid.domain.model.visible
import com.codeskraps.freqdroid.domain.model.withIndicator
import com.codeskraps.freqdroid.domain.model.withoutGroup
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.columnGroups
import com.codeskraps.freqdroid.domain.chart.saveSubplotHeights
import com.codeskraps.freqdroid.domain.chart.subplotHeightsFor
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.chartlib.model.ChartOrder
import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.chartlib.util.parseIsoToMs
import com.codeskraps.freqdroid.feature.common.ui.PendingOrderLevel
import com.codeskraps.freqdroid.feature.common.ui.chartCloseTimestampMs
import com.codeskraps.freqdroid.feature.common.ui.chartOrders
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.domain.sync.FocusHandle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKey
import com.codeskraps.freqdroid.domain.sync.SyncKind
import kotlin.time.Duration.Companion.seconds

/** The plot config picked for every chart before each bot kept its own; a bot's first default. */
private const val KEY_LEGACY_SELECTED_PLOT_CONFIG = "selected_plot_config_id"

/** The template a bot's chart starts from when it was never changed: the strategy's own. */
internal const val STRATEGY_TEMPLATE_NAME = "Strategy"

/** Starts the name of a template that is the set a backtest's chart shows, one per strategy: not one of the user's. */
internal const val CHART_SET_PREFIX = "@chart/"

/** How often an open chart fetches its candles and trades again. */
internal const val CHART_REFRESH_INTERVAL_MS = 30_000L

/** How long after candles couldn't be had panning asks again. */
private const val SLIDE_RETRY_MS = 5_000L

/** How often an open chart wants the pair's current rate: as often as the bot's own loop reads it. */
private val PRICE_INTERVAL = 5.seconds

/** More of a backtest's candles, [later] or earlier ones: asked for, or [failed]. */
data class MoreCandles(val later: Boolean, val failed: Boolean = false)

data class ChartState(
    /** The bot's candles; [drawnCandles] goes on to now. */
    val candles: List<Candle> = emptyList(),
    /** When [candles] were asked for. */
    val candlesAtMs: Long = 0,
    /** The candles since [candles], from the pair's current rate (LiveCandles.kt). */
    val live: List<Candle> = emptyList(),
    val trades: List<ChartTrade> = emptyList(),
    val annotations: List<ChartAnnotation> = emptyList(),
    val pair: String = "",
    /** What [candles] are in. */
    val timeframe: String = "",
    /** The strategy's; blank until its candles were read once. */
    val ownTimeframe: String = "",
    /** What else the chart can show ([ChartViewModel.show]); empty when there's nothing. */
    val others: List<ChartCandles> = emptyList(),
    /** [others] was read, or couldn't be; false while a pair's are on their way. */
    val othersKnown: Boolean = false,
    /** Which of [others] it shows; null for the strategy's own. */
    val other: ChartCandles? = null,
    /** [visibleCandles] of [other], which isn't kept. */
    val otherVisible: Float? = null,
    /** The chart's bot, from its route; null until loaded (or when it's gone). */
    val bot: Bot? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    /** When the candles last loaded; null until the first fetch succeeds. */
    val lastUpdatedMs: Long? = null,
    /**
     * The indicators this bot's chart shows (hidden ones too), kept per bot. Until the user
     * changes it, the strategy's plot config (or the one picked for every chart before).
     */
    val plot: PlotConfig = PlotConfig(name = ""),
    /** [plot] is the bot's (loaded after the strategy's): until then the sheet stays shut. */
    val plotReady: Boolean = false,
    /** This bot's saved templates, and those from before templates were per bot. */
    val templates: List<PlotConfig> = emptyList(),
    val indicatorData: Map<String, List<Double?>> = emptyMap(),
    val availableColumns: List<String> = emptyList(),
    val strategyConfig: PlotConfig? = null,
    val openTradeStopLoss: Double? = null,
    val openTradeLiquidationPrice: Double? = null,
    val pendingOrders: List<PendingOrderLevel> = emptyList(),
    /** Indicator pane heights the user dragged, by subplot name; empty = every pane at its default. */
    val subplotHeights: Map<String, Float> = emptyMap(),
    /** The strategy's entry and exit signals on the chart (the Indicators sheet's eye), per bot. */
    val showSignals: Boolean = true,
    /** The strategy's annotations (`plot_annotations`) on the chart (the sheet's eye), per bot. */
    val showAnnotations: Boolean = true,
    /** The zoom the user last pinched to on this bot's chart, as candles across it; null for the default. */
    val visibleCandles: Float? = null,
    /** Where in a backtest this is; null on a bot's chart. */
    val run: RunPosition? = null,
    /** The end of a backtest's chart more candles are on their way to, or couldn't be had for. */
    val more: MoreCandles? = null,
    /** The server's candles aren't those a backtest ran on ([pricesDiffer]). */
    val pricesDiffer: Boolean = false,
) {
    /** What the chart opens at: [visibleCandles], or wider for a long trade of a backtest. */
    val shownCandles: Float?
        get() = run?.fit ?: zoom

    /** The zoom of the candles shown. */
    internal val zoom: Float?
        get() = if (other == null) visibleCandles else otherVisible

    /** What a backtest's strategy draws couldn't be read (one that draws nothing has an empty config). */
    val plotUnknown: Boolean
        get() = run != null && other == null && plotReady && strategyConfig == null

    /** The signal kinds the bot's candles carry: the sheet lists Signals only with one. */
    internal val signalKinds: List<SignalKind>
        get() = signalKinds(indicatorData)

    /** The bot's annotations and the signals, each when shown. */
    val chartAnnotations: List<ChartAnnotation>
        get() = (if (showAnnotations) annotations else emptyList()) +
            (if (showSignals) chartSignals(candles, indicatorData) else emptyList())

    /** What the chart draws: [candles], then the [live] ones. */
    internal val drawnCandles: List<Candle>
        get() = withLive(candles, live)

    /** [indicatorData] for [drawnCandles]. */
    internal val drawnIndicators: Map<String, List<Double?>>
        get() = withLive(indicatorData, candles, live, drawnPlot)

    /** [plot] without its hidden indicators. */
    val shownPlot: PlotConfig
        get() = plot.visible()

    /** The timeframe shown, with its pair when it isn't the chart's. */
    val candlesName: String
        get() = if (other == null) timeframe else other.name

    /** The candles are the trades' pair's. */
    internal val hasTrades: Boolean
        get() = other?.isOwnPair != false

    /** What the chart draws: [shownPlot], or what of it [other] has ([carriedTo]). */
    internal val drawnPlot: PlotConfig
        get() = if (other == null) shownPlot else shownPlot.carriedTo(other, availableColumns)

    /** [trades] on the candles that hold them: ChartLib puts one on the nearest, which can be the next. */
    internal val drawnTrades: List<ChartTrade>
        get() = if (other == null) trades else drawnCandles.let { drawn -> trades.map { it.on(drawn, timeframe) } }
}

private const val OWN_CANDLES = "own"

/** Names the candles in the settings: the pair itself is left out, so the pick holds on the bot's other pairs. */
private val ChartCandles?.key: String
    get() = if (this == null) OWN_CANDLES else if (isOwnPair) timeframe else "$timeframe $pair"

class ChartViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val remoteDataSource: BotStatsRemoteDataSource,
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val tradeRemoteDataSource: TradeRemoteDataSource,
    private val plotConfigLocalDataSource: PlotConfigLocalDataSource,
    private val settings: SettingsLocalDataSource,
    botEvents: BotEventSource = NoBotEvents,
    /** Set for a backtest, whose candles it has instead of a bot's. */
    private val run: ChartRun? = null,
    /** For the pair's current rate between two candles; null for a backtest, which has none. */
    private val engine: SyncEngine? = null
) : ViewModel() {

    private val _state = MutableStateFlow(ChartState())

    // The chart's candle closed, or one of its bot's trades changed: redraw now.
    private val nudges = BotEventNudges(botEvents, viewModelScope) { event ->
        val shown = _state.value
        event.botId == shown.bot?.id && when (event) {
            is BotEvent.NewCandle -> event.pair == shown.pair && event.timeframe == shown.ownTimeframe
            is BotEvent.TradesChanged -> true
            else -> false
        }
    }
    val state: StateFlow<ChartState> = _state.asStateFlow()

    private val _view = MutableStateFlow<LongRange?>(null)
    /** What of a backtest is in view, from its first to its last candle. Apart from [state], as every pan changes it. */
    val view: StateFlow<LongRange?> = _view.asStateFlow()

    /** [load] has started reading the bot. */
    private var loading = false

    /** The trade of a backtest to open on ([ChartRun]). */
    private var openOn: Int? = null

    /**
     * The chart of [botId] on [pair], once: a chart is always opened on a bot and pair, so
     * there's nothing to pick. A blank [pair] falls back to the bot's first whitelisted pair.
     */
    fun load(pair: String, botId: Long, tradeId: Int? = null) {
        // Once: the workspace's chart asks again when its pair changes (a blank one, then the first
        // position's once the bot's trades are read) while the bot is still being read.
        if (_state.value.bot != null || loading) return
        loading = true
        openOn = tradeId
        _state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val bot = botLocalDataSource.getBotById(botId)
            if (bot == null) {
                loading = false
                _state.update { it.copy(error = "Bot not found", isLoading = false) }
                return@launch
            }
            val showSignals = settings.getString(ViewStateKeys.chartSignals(bot.id), "true") != "false"
            val showAnnotations = settings.getString(ViewStateKeys.chartAnnotations(bot.id), "true") != "false"
            val visibleCandles = settings.getString(ViewStateKeys.chartVisibleCandles(bot.id), "")
                .toFloatOrNull()?.takeIf { it > 0f && it.isFinite() }
            _state.update {
                it.copy(
                    // A pair showPair set meanwhile stays: it's the one asked for last.
                    bot = bot, pair = it.pair.ifEmpty { pair }, showSignals = showSignals, showAnnotations = showAnnotations,
                    visibleCandles = visibleCandles
                )
            }
            launch {
                plotConfigLocalDataSource.observeTemplates(botId).collectLatest { templates ->
                    _state.update { it.copy(templates = templates.filterNot { t -> t.name.startsWith(CHART_SET_PREFIX) }) }
                }
            }
            loadPairAndStrategy(bot, pair)
        }
    }

    /**
     * Another of the bot's pairs on the same chart (the bot workspace's chart): its candles and
     * trades replace the shown ones, which go at once so the old pair's never sit under the new
     * name. The indicators, zoom and pane heights are the bot's and stay.
     */
    fun showPair(pair: String) {
        if (pair.isBlank() || pair == _state.value.pair) return
        if (run != null) return showRunPair(run, pair)
        details.clear()
        forgetOthers()
        _state.update {
            it.copy(
                pair = pair, candles = emptyList(), live = emptyList(), trades = emptyList(), annotations = emptyList(),
                indicatorData = emptyMap(), openTradeStopLoss = null, openTradeLiquidationPrice = null,
                pendingOrders = emptyList(), lastUpdatedMs = null, error = null, isLoading = true
            )
        }
        // Before the bot's plot is loaded, loadPairAndStrategy fetches the pair now shown.
        if (_state.value.plotReady) fetch()
    }

    /** Another pair of a backtest, on its last trade. */
    private fun showRunPair(run: ChartRun, pair: String) {
        val shown = _state.value
        val bot = shown.bot ?: return
        val strategy = shown.run?.strategy ?: return
        // The old pair's candles, still on their way, would come under the new one's name.
        fetchJob?.cancel()
        stopSliding()
        pairJob?.cancel()
        forgetOthers()
        // Named at once: another pick before its trades are read is then a change from this one.
        _state.update {
            it.copy(
                pair = pair, candles = emptyList(), trades = emptyList(), annotations = emptyList(),
                indicatorData = emptyMap(), pricesDiffer = false, error = null, isLoading = true
            )
        }
        // Not fetchJob: fetch() sets that before this launch returns, and it would be lost.
        pairJob = viewModelScope.launch {
            val trades = tradeLocalDataSource.getTradesByBotAndPair(bot.id, pair)
            _state.update {
                // The old pair's chart may still be there to be told from.
                val place = (it.run?.place ?: 0) + 1
                it.copy(run = RunPosition.of(run, trades, null, it.visibleCandles).copy(strategy = strategy, place = place))
            }
            fetch()
        }
    }

    // ── The indicators sheet: every change shows at once and is kept for the bot ──

    /**
     * An indicator's [columns] (one [tag]) added where it belongs: where the strategy's plot config
     * draws it, else on the price chart when its values sit on the price scale (bands, averages)
     * and in a panel when they don't (RSI, MACD). FreqTrade places only the plot config's
     * indicators, so the rest is read from the data, fetched first when the chart doesn't have it.
     */
    fun addIndicator(tag: String, columns: List<String>) {
        val shown = _state.value
        val strategyPanel = columns.firstNotNullOfOrNull { shown.strategyConfig.placeOf(it) }
        when {
            strategyPanel != null -> placeIndicator(tag, columns, onMain = strategyPanel == Panel.Main)
            columns.all { it in shown.indicatorData } -> placeIndicator(
                tag, columns, onMain = isOnPriceScale(columns.mapNotNull { shown.indicatorData[it] }, shown.candles)
            )
            else -> {
                val bot = shown.bot ?: return
                val pair = shown.pair.ifEmpty { return }
                viewModelScope.launch {
                    val result = try {
                        candlesOf(bot, pair, columns)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Napier.w("Chart: couldn't fetch $columns to place them: ${e.message}")
                        null
                    }
                    val onMain = result != null &&
                        isOnPriceScale(columns.mapNotNull { result.indicatorData[it] }, result.candles)
                    placeIndicator(tag, columns, onMain)
                }
            }
        }
    }

    /**
     * [columns] on the price chart or, not [onMain], in a panel: the one the strategy draws them
     * in, else one named [tag] (joined when it's there already). Each line is styled as the
     * strategy draws it, else in the next free colour.
     */
    private fun placeIndicator(tag: String, columns: List<String>, onMain: Boolean) {
        val panel = if (onMain) Panel.Main else Panel.Sub(subplotFor(tag, columns))
        val plot = columns.fold(_state.value.plot) { plot, column ->
            plot.withIndicator(panel, column, strategyStyle(column) ?: IndicatorConfig(color = nextPaletteColor(plot)))
        }
        changePlot(plot)
    }

    /** The panel [columns] go in: where the strategy draws them, else [tag]. */
    private fun subplotFor(tag: String, columns: List<String>): String =
        columns.firstNotNullOfOrNull { (_state.value.strategyConfig.placeOf(it) as? Panel.Sub)?.name } ?: tag

    /** One line of an indicator restyled (the edit page). */
    fun updateIndicator(panel: Panel, column: String, change: (IndicatorConfig) -> IndicatorConfig) {
        changePlot(_state.value.plot.updateIndicator(panel, column, change))
    }

    /** The eye on one line of an indicator. */
    fun toggleLine(panel: Panel, column: String) =
        updateIndicator(panel, column) { it.copy(hidden = !it.hidden) }

    /** The Signals eye: the strategy's entry and exit signals on or off, kept per bot. */
    fun toggleSignals() {
        val botId = _state.value.bot?.id ?: return
        val show = !_state.value.showSignals
        settings.putString(ViewStateKeys.chartSignals(botId), show.toString())
        _state.update { it.copy(showSignals = show) }
    }

    /** The Annotations eye: the strategy's annotations on or off, kept per bot. */
    fun toggleAnnotations() {
        val botId = _state.value.bot?.id ?: return
        val show = !_state.value.showAnnotations
        settings.putString(ViewStateKeys.chartAnnotations(botId), show.toString())
        _state.update { it.copy(showAnnotations = show) }
    }

    /** The user pinched the chart: [visibleCandles] candles across it, kept for the bot's next visit. */
    fun setVisibleCandles(visibleCandles: Float) {
        val botId = _state.value.bot?.id ?: return
        if (!(visibleCandles > 0f && visibleCandles.isFinite())) return
        if (_state.value.other != null) {
            _state.update { it.copy(otherVisible = visibleCandles, run = it.run?.copy(fit = null)) }
            return
        }
        if (!isSecond) settings.putString(ViewStateKeys.chartVisibleCandles(botId), visibleCandles.toString())
        _state.update { it.copy(visibleCandles = visibleCandles, run = it.run?.copy(fit = null)) }
    }

    // ── Through a backtest ──

    /** To the pair's trade at [index] in [RunPosition.trades]. */
    fun showTrade(index: Int) = moveTo { it.atTrade(index, _state.value.zoom) }

    /** A chart's width of candles back, or on. */
    fun page(later: Boolean) = moveTo { it.paged(later, _state.value.zoom, _view.value) }

    private fun moveTo(where: (RunPosition) -> RunPosition?) {
        val position = _state.value.run?.let(where) ?: return
        stopSliding()
        // The old candles go at once: they'd sit under the new place's name.
        _state.update { it.copy(run = position, candles = emptyList(), error = null, isLoading = true) }
        fetch()
    }

    /**
     * The chart shows the candles from [firstMs] to [lastMs]: more are fetched before the user gets to
     * the end of those held, and the ones far behind let go ([RunChunk]).
     */
    fun setView(firstMs: Long, lastMs: Long) {
        val shown = _state.value
        // From the chart before this one, on its way out.
        if (shown.candles.isEmpty() || lastMs < shown.candles.first().timestamp || firstMs > shown.candles.last().timestamp) return
        if (shown.run == null) {
            _view.value = firstMs..lastMs
            return
        }
        val held = shown.run.window
        // A pair's data can start after the run did, or end before it.
        val view = (if (held.first <= shown.run.run.fromMs && firstMs <= shown.candles.first().timestamp) held.first else firstMs)..
            (if (held.last >= shown.run.run.toMs && lastMs >= shown.candles.last().timestamp) held.last else lastMs)
        _view.value = view
        if (shown.run.seen(view) != shown.run) _state.update { it.copy(run = it.run?.seen(view)) }
        if (shown.more?.failed != true || currentTimeMillis() - slideFailedMs > SLIDE_RETRY_MS) slide()
    }

    /** The candles that couldn't be had, once more. */
    fun retryMore() = slide()

    private var slideJob: Job? = null
    private var slideFailedMs = 0L

    private fun stopSliding() {
        slideJob?.cancel()
        _view.value = null
        _state.update { it.copy(more = null) }
    }

    /** One chunk after another until there's enough on both sides of the view. */
    private fun slide() {
        if (_state.value.run == null) return
        if (slideJob?.isActive == true || fetchJob?.isActive == true) return
        slideJob = viewModelScope.launch {
            var stretch = 1
            while (true) {
                val view = _view.value ?: break
                val shown = _state.value
                val position = shown.run ?: break
                val run = position.run
                val held = HeldCandles(position.window, shown.candles, shown.indicatorData, shown.annotations)
                val chunk = run.nextChunk(held, view, stretch) ?: break
                _state.update { it.copy(more = MoreCandles(chunk.later)) }
                val answer = try {
                    run.load(shown.other?.pair ?: shown.pair, chunk.range, shown.plot.columns.toList())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NoCandlesException) {
                    null
                } catch (e: Exception) {
                    Napier.w("Chart: no more candles for ${chunk.range}: ${e.message}")
                    slideFailedMs = currentTimeMillis()
                    _state.update { it.copy(more = MoreCandles(chunk.later, failed = true)) }
                    return@launch
                }
                // The user went on panning meanwhile.
                val now = if (answer == null) held.withNothingIn(chunk) else held.with(
                    HeldCandles(chunk.range, answer.candles.candles, answer.candles.indicatorData, answer.candles.annotations),
                    chunk, _view.value ?: view
                )
                stretch = if (now.candles === held.candles) nextStretch(stretch) else 1
                val moved = position.copy(window = now.window)
                val bot = shown.bot ?: break
                val trades = moved.trades.filter { shown.hasTrades && it.tradeId in moved.tradesShown }
                    .map { chartTrade(it, detailOf(bot.id, it)?.also { detail -> details[it.tradeId] = detail }) }
                _state.update {
                    it.copy(
                        candles = now.candles, indicatorData = now.indicators, annotations = now.annotations, trades = trades,
                        run = it.run?.copy(window = now.window, strategy = answer?.strategy ?: it.run.strategy),
                        pricesDiffer = pricesDiffer(now.candles, trades, run.candleMs)
                    )
                }
            }
            _state.update { it.copy(more = null) }
        }
    }

    /** A backtest's chart isn't asked for again by itself: what it lacks, the strategy's indicators too. */
    fun retry() {
        val shown = _state.value
        val bot = shown.bot ?: return
        if (!shown.plotUnknown) return fetch()
        _state.update { it.copy(isLoading = true, error = null) }
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val strategy = strategyOf(bot)
            val plot = initialPlot(bot, strategy)
            _state.update { it.copy(strategyConfig = strategy, plot = if (it.plot.columns.isEmpty()) plot else it.plot) }
            loadSubplotHeights()
            fetch()
        }
    }

    /** The whole indicator off the chart, every line of it. */
    fun removeIndicator(group: IndicatorGroup) {
        changePlot(_state.value.plot.withoutGroup(group))
    }

    /** A line back to how the strategy draws it (or a plain line in its colour), shown or hidden as it was. */
    fun resetLine(panel: Panel, column: String) = updateIndicator(panel, column) { cfg ->
        (strategyStyle(column) ?: IndicatorConfig(color = cfg.color)).copy(hidden = cfg.hidden)
    }

    /** The chart's indicators replaced by [template]'s (the strategy's, or a saved one). */
    fun loadTemplate(template: PlotConfig) {
        changePlot(PlotConfig(name = "", mainPlot = template.mainPlot, subplots = template.subplots))
    }

    /** The chart's indicators saved as this bot's template [name], replacing one by that name. */
    fun saveTemplate(name: String) {
        val botId = _state.value.bot?.id ?: return
        val plot = _state.value.plot
        viewModelScope.launch { plotConfigLocalDataSource.saveTemplate(botId, plot.copy(name = name)) }
    }

    fun deleteTemplate(id: Long) {
        viewModelScope.launch { plotConfigLocalDataSource.deleteTemplate(id) }
    }

    private fun strategyStyle(column: String): IndicatorConfig? {
        val strategy = _state.value.strategyConfig
        return strategy.placeOf(column)?.let { strategy?.indicator(it, column) }
    }

    private fun changePlot(plot: PlotConfig) {
        val before = _state.value.plot
        if (plot == before) return
        val botId = _state.value.bot?.id ?: return
        if (!_state.value.plotReady) return
        _state.update { it.copy(plot = plot) }
        viewModelScope.launch { plotConfigLocalDataSource.setActive(botId, plot) }
        if (plot.visible().subplots.keys != before.visible().subplots.keys) loadSubplotHeights()
        // A column the last fetch didn't bring: fetch again (the others are already there).
        if (!_state.value.indicatorData.keys.containsAll(plot.columns)) fetch()
    }

    /** The user dragged an indicator pane's top bar: [heights] has every pane on screen. */
    fun setSubplotHeights(heights: Map<String, Float>) {
        val botId = _state.value.bot?.id ?: return
        if (_state.value.other == null && !isSecond) settings.saveSubplotHeights(botId, heights)
        _state.update { it.copy(subplotHeights = heights) }
    }

    /** Saved heights, or the defaults once the panels on screen have changed. */
    private fun loadSubplotHeights() {
        val botId = _state.value.bot?.id ?: return
        // Another timeframe's panes are its own, and aren't kept.
        if (_state.value.other != null) return
        val heights = settings.subplotHeightsFor(botId, _state.value.shownPlot)
        _state.update { it.copy(subplotHeights = heights) }
    }

    /**
     * The set [bot]'s chart starts with: the one it showed last, else the plot config picked for
     * every chart before (that's what the user had), else the strategy's. Not saved until changed,
     * so a bot never changed follows its strategy.
     */
    private suspend fun initialPlot(bot: Bot, strategy: PlotConfig?): PlotConfig {
        plotConfigLocalDataSource.getActive(bot.id)?.let { return it }
        val legacyId = settings.getString(KEY_LEGACY_SELECTED_PLOT_CONFIG, "").toLongOrNull()
        legacyId?.let { plotConfigLocalDataSource.getById(it) }?.let {
            return PlotConfig(name = "", mainPlot = it.mainPlot, subplots = it.subplots)
        }
        return PlotConfig(name = "", mainPlot = strategy?.mainPlot.orEmpty(), subplots = strategy?.subplots.orEmpty())
    }

    private var fetchJob: Job? = null
    /** Reading a backtest pair's trades, before [fetchJob] gets its candles. */
    private var pairJob: Job? = null
    private var refreshJob: Job? = null
    private var priceJob: Job? = null

    /**
     * While the chart is on screen: the chart now when it was already loaded (coming back to it),
     * then the chart every
     * [CHART_REFRESH_INTERVAL_MS] until [stopAutoRefresh]. A fetch still running skips a tick.
     * Between them the newest candle follows the pair's current rate ([followPrice]).
     */
    fun startAutoRefresh() {
        if (run != null || refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            if (_state.value.candles.isNotEmpty()) fetch()
            while (true) {
                nudges.await(CHART_REFRESH_INTERVAL_MS)
                if (fetchJob?.isActive != true) fetch()
            }
        }
        priceJob = engine?.let { viewModelScope.launch { followPrice(it) } }
    }

    fun stopAutoRefresh() {
        refreshJob?.cancel()
        refreshJob = null
        priceJob?.cancel()
        priceJob = null
    }

    /**
     * Puts the current rate of the pair's open trade in [ChartState.live], each time `/status`
     * answers and again when the candles under it change. A pair with no open trade has no rate in
     * FreqTrade's API, and stays at (or, once it closes, goes back to) the bot's last candle.
     */
    private suspend fun followPrice(engine: SyncEngine) {
        val botId = _state.map { it.bot?.id }.first { it != null } ?: return
        val focus: FocusHandle = engine.focus(SyncKind.OpenTrades, setOf(botId), PRICE_INTERVAL)
        try {
            val answered = engine.status.map { it[SyncKey(SyncKind.OpenTrades, botId)]?.lastSuccessMs }.distinctUntilChanged()
            val shown = _state.map { ShownCandles(it.pair, it.other, it.candles.isEmpty(), it.candlesAtMs) }.distinctUntilChanged()
            combine(answered, shown) { atMs, candles -> atMs to candles.pair }.collect { (atMs, pair) ->
                if (atMs == null) return@collect
                val price = tradeLocalDataSource.observeOpenTrades().first()
                    .firstOrNull { it.botId == botId && it.pair == pair && it.currentRate != null }?.currentRate
                _state.update {
                    val last = it.candles.lastOrNull()
                    val candleMs = liveCandleMs(it.timeframe)
                    if (it.pair != pair || !it.hasTrades || last == null || candleMs == null) it
                    // The trade closed: a candle left at its last rate would look current.
                    else if (price == null) it.copy(live = emptyList())
                    else it.copy(live = it.live.withPrice(price, atMs, last, it.candlesAtMs, candleMs))
                }
            }
        } finally {
            focus.release()
        }
    }

    /** What the price goes on: other candles, even had in the same millisecond, need it again. */
    private data class ShownCandles(val pair: String, val other: ChartCandles?, val none: Boolean, val atMs: Long)

    /** The strategy's own candles: a bot's newest, or those of the backtest's stretch on screen. */
    private suspend fun candlesOf(bot: Bot, pair: String, columns: List<String>?): CandleResult {
        val position = _state.value.run ?: return remoteDataSource.fetchCandles(bot, pair, columns)
        val own = run ?: position.run
        // Another timeframe's stretch can be years of these: its end will do.
        val from = if (position.run === own) position.window.first
        else maxOf(position.window.first, position.window.last - MAX_WINDOW_CANDLES * own.candleMs)
        val answer = own.load(pair, from..position.window.last, columns.orEmpty())
        if (position.run === own) _state.update { it.copy(run = it.run?.copy(strategy = answer.strategy)) }
        return answer.candles
    }

    // ── Other timeframes and pairs ──

    /** Reading [ChartState.others], and what it was last read for. */
    private var othersJob: Job? = null
    private var othersOf: Any? = null

    /**
     * What else there is to show, once the strategy's own candles said which columns it has. Read again
     * for another pair, or when the strategy changed.
     */
    private fun loadOthers(bot: Bot, pair: String, columns: List<String>) {
        val of = pair to columnGroups(columns)
        if (of == othersOf || othersJob?.isActive == true) return
        othersJob = viewModelScope.launch {
            val others = try {
                run?.others(pair, columns) ?: remoteDataSource.fetchOtherCandles(bot, pair, columns)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The chart is fine without: asked again with its next candles.
                Napier.w("Chart: couldn't read what else there is to show: ${e.message}")
                _state.update { it.copy(othersKnown = true) }
                return@launch
            }
            othersOf = of
            _state.update { it.copy(others = others, othersKnown = true) }
        }
    }

    private fun forgetOthers() {
        othersJob?.cancel()
        othersJob = null
        othersOf = null
        _state.update { it.copy(others = emptyList(), othersKnown = false, other = null, otherVisible = null, timeframe = it.ownTimeframe) }
        loadSubplotHeights()
    }

    /** [other]'s candles in place of those shown, about the same dates in view; null for the strategy's own. */
    fun show(other: ChartCandles?) {
        val shown = _state.value
        if (other == shown.other || shown.bot == null) return
        val view = _view.value
        if (isSecond) settings.putString(ViewStateKeys.chartSecondCandles(shown.bot.id), other.key)
        fetchJob?.cancel()
        stopSliding()
        _state.update {
            it.copy(
                other = other,
                otherVisible = other?.let { of -> sameSpan(shown.shownCandles, shown.timeframe, of.timeframe) },
                run = it.run?.on(other?.let { of -> run?.on(of) } ?: run ?: it.run.run, view),
                timeframe = other?.timeframe ?: it.ownTimeframe,
                // They go at once: they'd be under the new timeframe's name.
                candles = emptyList(), live = emptyList(), trades = emptyList(), annotations = emptyList(), indicatorData = emptyMap(),
                pricesDiffer = false, subplotHeights = emptyMap(), error = null, isLoading = true
            )
        }
        loadSubplotHeights()
        fetch()
    }

    // ── The second of two charts ──

    /** Its zoom and pane heights aren't the bot's, and what it can show is the first's to say. */
    private var isSecond = false

    /**
     * The second chart beside [first]'s: the same pair, indicators and [ChartState.others], on the candles
     * last picked for it on this bot, else a longer timeframe of the pair. Called again whenever any of
     * those change.
     */
    fun follow(first: ChartState) {
        isSecond = true
        val shown = _state.value
        val bot = first.bot
        if (bot == null || !first.plotReady || first.others.isEmpty() || first.ownTimeframe.isEmpty()) {
            // Another pair's are being read.
            if (shown.pair != first.pair) {
                fetchJob?.cancel()
                stopSliding()
                _state.value = ChartState(isLoading = true)
            }
            return
        }
        if (shown.bot?.id == bot.id && shown.pair == first.pair && shown.others == first.others) {
            _state.update { it.copy(plot = first.plot, strategyConfig = first.strategyConfig, showSignals = first.showSignals, showAnnotations = first.showAnnotations) }
            if (!shown.indicatorData.keys.containsAll(_state.value.drawnPlot.columns)) fetch()
            return
        }
        fetchJob?.cancel()
        stopSliding()
        val key = settings.getString(ViewStateKeys.chartSecondCandles(bot.id), "")
        val other = if (key == OWN_CANDLES) null
        else first.others.firstOrNull { it.key == key } ?: first.others.besides(first)
        _state.value = ChartState(
            bot = bot, pair = first.pair, ownTimeframe = first.ownTimeframe, others = first.others, othersKnown = true,
            other = other, timeframe = other?.timeframe ?: first.ownTimeframe, availableColumns = first.availableColumns,
            strategyConfig = first.strategyConfig, plot = first.plot, plotReady = true, visibleCandles = first.visibleCandles,
            showSignals = first.showSignals, showAnnotations = first.showAnnotations,
            run = run?.let { own -> first.run?.on(other?.let(own::on) ?: own, view = null) },
            isLoading = true
        )
        loadSubplotHeights()
        fetch()
    }

    /** A backtest's chart to where [ms] is, when that isn't among the candles it holds: its new [RunPosition.place]. */
    fun lookAt(ms: Long): Int? {
        val position = _state.value.run?.around(ms) ?: return null
        moveTo { position }
        return position.place
    }

    /** The candles of what's shown, with the indicators it has of [ChartState.plot]. */
    private suspend fun shownCandlesOf(bot: Bot, pair: String): CandleResult {
        val shown = _state.value
        // Read now, not from before the launch: an indicator added since needs its column.
        val other = shown.other ?: return candlesOf(bot, pair, shown.plot.columns.toList().ifEmpty { null })
        val position = shown.run
        if (position != null) return position.run.load(other.pair, position.window, emptyList()).candles
        val answer = remoteDataSource.fetchCandlesOf(
            bot, pair, other, shown.plot.carriedTo(other, shown.availableColumns).columns.toList()
        )
        if (answer.candles.isEmpty()) {
            throw NoCandlesException("The bot has no ${other.name} candles now.", 0)
        }
        return answer
    }

    private fun fetch() {
        val pair = _state.value.pair.ifEmpty { return }
        val currentState = _state.value
        val bot = currentState.bot ?: return
        // The newest request wins (an indicator added while a refresh is under way).
        fetchJob?.cancel()
        // It would add candles without the column this fetch is for.
        slideJob?.cancel()
        fetchJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, more = null) }
            try {
                val askedAtMs = currentTimeMillis()

                coroutineScope {
                    val candlesDeferred = async { shownCandlesOf(bot, pair) }
                    // The bot's open trades from /status, as the Bot screen lists them: the cache
                    // may not have a trade that just opened, or still have one that just closed.
                    val liveDeferred = async { liveOpenTrades(bot) }
                    val cachedDeferred = async { tradeLocalDataSource.getTradesByBotAndPair(bot.id, pair) }

                    val candleResult = candlesDeferred.await()
                    val timeframe = candleResult.timeframe
                    val candles = candleResult.candles
                    val annotations = candleResult.annotations
                    val indicatorData = candleResult.indicatorData
                    val availableColumns = candleResult.availableColumns
                    val other = _state.value.other
                    val hasTrades = _state.value.hasTrades
                    val live = liveDeferred.await()?.filter { hasTrades && it.pair == pair }
                    val inWindow = _state.value.run?.tradesShown
                    val trades = chartTradesOf(cachedDeferred.await(), live)
                        .filter { hasTrades && (inWindow == null || it.tradeId in inWindow) }

                    val detailedPairs = trades.map { t -> async { t to detailOf(bot.id, t) } }.awaitAll()
                    detailedPairs.forEach { (_, detail) -> detail?.let { details[it.tradeId] = it } }

                    // A trade whose entry hasn't filled has nothing to mark yet (ChartLib would put
                    // an entry at open_date, when the order was placed); its Limit line shows it.
                    val chartTrades = detailedPairs.filterNot { (t, _) -> t.isPendingEntry }.map { (t, detail) -> chartTrade(t, detail) }

                    // FreqTrade keeps one open trade per pair. Without /status, a cached row the
                    // bot itself says is closed doesn't count.
                    val openPair = detailedPairs.firstOrNull { (t, detail) -> t.isOpen && detail?.isOpen != false }
                    val openTrade = openPair?.first
                    val openDetail = openPair?.second
                    val shown = _state.value
                    // A request that failed keeps the lines that were there.
                    val pending = when {
                        live != null -> pendingOrderLevels(live)
                        openDetail != null -> pendingOrderLevels(openDetail)
                        openTrade != null -> shown.pendingOrders
                        else -> emptyList()
                    }
                    val keepLevels = openTrade != null && openDetail == null

                    val candleMs = liveCandleMs(timeframe)
                    _state.update {
                        it.copy(
                            candles = candles,
                            candlesAtMs = askedAtMs,
                            live = candles.lastOrNull()?.let { last -> candleMs?.let { ms -> it.live.after(last, askedAtMs, ms) } }.orEmpty(),
                            trades = chartTrades,
                            annotations = annotations,
                            timeframe = timeframe,
                            ownTimeframe = if (other == null) timeframe else it.ownTimeframe,
                            indicatorData = indicatorData,
                            // Which the strategy has: another timeframe's answer doesn't say.
                            availableColumns = if (other == null) availableColumns else it.availableColumns,
                            openTradeStopLoss = if (keepLevels) shown.openTradeStopLoss else openDetail?.stopLossAbs,
                            openTradeLiquidationPrice =
                                if (keepLevels) shown.openTradeLiquidationPrice else openDetail?.liquidationPrice,
                            pendingOrders = pending,
                            pricesDiffer = _state.value.run?.let { at -> pricesDiffer(candles, chartTrades, at.run.candleMs) } == true,
                            isLoading = false,
                            lastUpdatedMs = currentTimeMillis()
                        )
                    }
                    if (other == null && !isSecond) loadOthers(bot, pair, availableColumns)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Chart: fetch error ${e::class.simpleName}: ${e.message}", e)
                // Without a refresh to come, a backtest's says so in place of the candles, with a Retry.
                _state.update {
                    it.copy(
                        isLoading = false, error = e.message ?: "Couldn't load the chart", candles = if (run != null) emptyList() else it.candles,
                        // Nothing to show with it until there are candles: a second chart would only wait.
                        othersKnown = true
                    )
                }
            }
        }
        // The view may have moved, or the zoom changed, while this was under way.
        fetchJob?.invokeOnCompletion { stopped -> if (stopped == null) slide() }
    }

    /**
     * Trade details by trade id, from earlier fetches: a closed trade's never changes, so it's
     * fetched once; an open trade's is fetched each time, the last one standing in when that fails.
     */
    private val details = mutableMapOf<Int, TradeDetail>()

    private suspend fun detailOf(botId: Long, trade: Trade): TradeDetail? {
        val cached = details[trade.tradeId]
        if (cached != null && !cached.isOpen && !trade.isOpen) return cached
        return try {
            tradeRemoteDataSource.fetchTradeDetail(botId, trade.tradeId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.w("Chart: failed to fetch detail for trade ${trade.tradeId}: ${e.message}")
            cached
        }
    }

    /** [bot]'s open trades from `/status`; null when it couldn't be reached (or isn't enabled). */
    private suspend fun liveOpenTrades(bot: Bot): List<Trade>? = try {
        tradeRemoteDataSource.fetchOpenTrades(bot.id)[bot.id]?.getOrNull()?.trades
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.w("Chart: couldn't fetch open trades: ${e.message}")
        null
    }

    /** The strategy's plot config; null when it couldn't be read. */
    private suspend fun strategyOf(bot: Bot): PlotConfig? = try {
        remoteDataSource.fetchPlotConfig(bot)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.w("Chart: couldn't read the strategy's plot config: ${e.message}")
        null
    }

    /**
     * The strategy's plot config (what it suggests, and the chart's start when the bot's was never
     * changed), the bot's indicators, the pair if blank, then the candles.
     */
    private suspend fun loadPairAndStrategy(bot: Bot, pair: String) {
        val strategyConfig = strategyOf(bot)
        // The pair shown now: showPair may have changed it while the strategy loaded.
        val shownPair = _state.value.pair.ifEmpty { pair }.ifEmpty {
            try {
                remoteDataSource.fetchPairlistInfo(bot).whitelist.sorted().firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Chart: pairlist error ${e::class.simpleName}: ${e.message}", e)
                null
            }.orEmpty()
        }
        val plot = initialPlot(bot, strategyConfig)
        val position = run?.let {
            RunPosition.of(it, tradeLocalDataSource.getTradesByBotAndPair(bot.id, shownPair), openOn, _state.value.visibleCandles)
        }
        // Again: showPair may have set one while the whitelist was read.
        _state.update {
            it.copy(
                pair = it.pair.ifEmpty { shownPair }, strategyConfig = strategyConfig, plot = plot, plotReady = true, run = position,
                // Nothing to fetch without a pair.
                isLoading = it.pair.ifEmpty { shownPair }.isNotEmpty()
            )
        }
        loadSubplotHeights()
        fetch()
    }
}

/** [trade] as ChartLib marks it, each fill from its [detail] when there is one. */
private fun chartTrade(trade: Trade, detail: TradeDetail?): ChartTrade {
    val orders = detail?.orders?.let { chartOrders(it, trade.isShort) } ?: emptyList()
    return ChartTrade(
        openTimestampMs = parseIsoToMs(trade.openDate),
        closeTimestampMs = chartCloseTimestampMs(trade.closeDate, orders),
        openRate = trade.openRate,
        closeRate = trade.closeRate,
        profitRatio = trade.profitRatio,
        isShort = trade.isShort,
        isOpen = trade.isOpen,
        orders = orders
    )
}

/**
 * The trades the chart marks: the bot's [live] open trades on the pair (`/status`) and the cached
 * closed ones. A cached row still open that `/status` no longer has has closed or was deleted on
 * the bot, and is left out until the cache catches up. Without `/status` ([live] null), the cache.
 */
internal fun chartTradesOf(cached: List<Trade>, live: List<Trade>?): List<Trade> {
    if (live == null) return cached
    val liveIds = live.mapTo(mutableSetOf()) { it.tradeId }
    return cached.filter { !it.isOpen && it.tradeId !in liveIds } + live.filter { it.isOpen }
}

/** The resting orders of [openTrades] as the chart's Limit / Exit lines: the Bot screen's Orders. */
internal fun pendingOrderLevels(openTrades: List<Trade>): List<PendingOrderLevel> =
    openTrades.filter { it.isOpen }.openOrders().map { PendingOrderLevel(it.price, it.isEntry, it.orderTag, it.isShort) }

/** The same from a trade's detail, when `/status` couldn't be reached. A stoploss order isn't one. */
internal fun pendingOrderLevels(detail: TradeDetail): List<PendingOrderLevel> =
    detail.orders.filter { it.isOpen && it.side.lowercase() != "stoploss" }.map { order ->
        PendingOrderLevel(
            price = order.safePrice,
            isEntry = order.side.lowercase() == if (detail.isShort) "sell" else "buy",
            label = order.orderTag,
            isShort = detail.isShort
        )
    }
