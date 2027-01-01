package com.codeskraps.freqdroid.feature.backtest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestRunner
import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.domain.backtest.BacktestServerGoneException
import com.codeskraps.freqdroid.domain.datasource.BacktestJobDataSource
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/**
 * @property setup null until the server has answered.
 * @property loadError why it couldn't be asked.
 * @property strategy the picked one, once the server has loaded it.
 * @property strategyError the picked one couldn't be loaded; it can still be tried.
 * @property bots the trading bots a form can be filled in from.
 */
data class BacktestNewState(
    val server: Bot? = null,
    val setup: BacktestSetup? = null,
    val loadError: String? = null,
    val form: BacktestForm = BacktestForm(),
    val strategy: BacktestStrategy? = null,
    val strategyError: String? = null,
    val bots: List<Bot> = emptyList(),
    /** The bot it was filled in from, until another strategy is picked. */
    val filledFrom: FilledFrom? = null,
    /** What filling in from a bot couldn't do. */
    val fillNote: String? = null,
    /** A bot is being asked for its setup, which then fills in the form. */
    val asksBot: Boolean = false,
    val starting: Boolean = false,
    val startError: String? = null,
    val progress: BacktestProgress? = null
) {
    val problems: FormProblems get() = setup?.let { form.problems(it, strategy) } ?: FormProblems()
    val canStart: Boolean get() = setup != null && !starting && !asksBot && progress !is BacktestProgress.Running && problems.none
}

/** The form that runs a backtest on one server. The run itself is [BacktestRunner]'s, and goes on without the form. */
class BacktestNewViewModel(
    private val bots: BotLocalDataSource,
    private val jobs: BacktestJobDataSource,
    private val runner: BacktestRunner,
    private val downloader: CandleDownloader,
    private val cache: BotStatsCacheLocalDataSource,
    private val settings: SettingsLocalDataSource,
    /** Fetches what the form takes from a bot, unless it's fresh. */
    private val refresh: suspend (botId: Long) -> Unit = {},
    private val now: () -> Long = ::currentTimeMillis
) : ViewModel() {

    private val _state = MutableStateFlow(BacktestNewState())
    val state: StateFlow<BacktestNewState> = _state.asStateFlow()

    /** A bot to run for: what the route asks for. */
    private data class ForBot(val id: Long, val sinceMs: Long?)

    private var serverId: Long? = null
    private var forBot: ForBot? = null

    /** [forBot] is still to be filled in from. */
    private var toFill = false
    private var loading: Job? = null
    private var loadingStrategy: Job? = null
    private var filling: Job? = null
    private var asking: Job? = null

    init {
        viewModelScope.launch {
            runner.runs.collect { runs -> _state.update { it.copy(progress = runs[serverId]) } }
        }
        viewModelScope.launch {
            // It may have a timeframe now that it hadn't, also from a download that failed on the way.
            downloader.downloads.map { it[serverId] }.distinctUntilChanged().collect { if (it is DownloadProgress.Finished || it is DownloadProgress.Failed) refreshSetup() }
        }
    }

    /**
     * For [id]'s server, and to run [botId]'s setup since [sinceMs] or since it started; does nothing when it is
     * already, so the screen can ask on every visit.
     */
    fun open(id: Long, botId: Long? = null, sinceMs: Long? = null) {
        val bot = botId?.let { ForBot(it, sinceMs) }
        if (serverId == id && forBot == bot) return
        serverId = id
        forBot = bot
        toFill = bot != null
        // What another server still answers isn't this one's.
        loadingStrategy?.cancel()
        filling?.cancel()
        asking?.cancel()
        _state.value = BacktestNewState(form = saved(id), progress = runner.runs.value[id], asksBot = toFill)
        load()
    }

    fun load() {
        val id = serverId ?: return
        _state.update { it.copy(loadError = null) }
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val server = bots.getBotById(id) ?: throw BacktestServerGoneException()
                _state.update { it.copy(server = server, bots = bots.getEnabledBots()) }
                val setup = jobs.setup(server)
                _state.update { it.copy(setup = setup) }
                loadStrategy()
                runner.look(server)
                // Not in this job: another bot picked meanwhile takes its place.
                forBot?.takeIf { toFill }?.let { asking = viewModelScope.launch { fillFor(it) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _state.update { it.copy(loadError = e.message ?: "The server didn't answer.") }
            }
        }
    }

    /** What the server has, asked again behind the form as it's filled in. */
    private suspend fun refreshSetup() {
        val server = _state.value.server ?: return
        if (_state.value.setup == null) return
        try {
            val setup = jobs.setup(server)
            if (serverId == server.id) _state.update { it.copy(setup = setup) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun edit(change: (BacktestForm) -> BacktestForm) {
        val before = _state.value.form.strategy
        _state.update { it.copy(form = change(it.form), startError = null, fillNote = null) }
        if (_state.value.form.strategy != before) {
            // The parameters were the other strategy's.
            filling?.cancel()
            _state.update { it.copy(form = it.form.copy(parameters = emptyMap()), filledFrom = null) }
            loadStrategy()
        }
    }

    /**
     * What [bot] trades with, as far as it says. Its pairs and its strategy's code stay the server's, so its strategy is
     * asked for too, to say whether they are the same.
     */
    fun fillFrom(bot: Bot) {
        toFill = false
        filling?.cancel()
        asking?.cancel()
        asking = viewModelScope.launch { fill(bot) }
    }

    /** The form for running [of]'s setup over the days it has traded, with its parameters. */
    private suspend fun fillFor(of: ForBot) {
        toFill = false
        val bot = bots.getBotById(of.id)
        if (bot == null) _state.update { it.copy(asksBot = false, fillNote = "The bot to backtest isn't in FreqDroid any more.") }
        else fill(bot, of)
    }

    private suspend fun fill(bot: Bot, run: ForBot? = null) {
        _state.update { it.copy(asksBot = true) }
        // Not known yet after a reload in the browser, where nothing asks a bot that isn't on screen.
        val known = cache.observeGeneralInfo(bot.id).first() != null
        withTimeoutOrNull(if (known) REFRESH_KNOWN_MS else REFRESH_MS) { refresh(bot.id) }
        _state.update { it.copy(asksBot = false) }
        val info = cache.observeGeneralInfo(bot.id).first()?.value
        if (info == null) {
            _state.update { it.copy(fillNote = "${bot.name} hasn't answered yet, so its setup isn't known.") }
            return
        }
        val here = _state.value.setup?.stakeCurrency.orEmpty()
        val sameMoney = here.isBlank() || info.stakeCurrency.isBlank() || here.equals(info.stakeCurrency, ignoreCase = true)
        val balance = cache.observeBalance(bot.id).first()?.value?.startingCapital ?: 0.0
        val pairs = cache.observePairlist(bot.id).first()?.value?.whitelist.orEmpty()
        val started = tradeTimeMs(info.botStartDate.ifBlank { info.firstTradeDate })?.let(::dayOf)
        // A bot whose strategy changed on the way is tested from then on: that day is kept for the next time.
        val picked = settings.getString(ViewStateKeys.backtestSince(bot.id), "").toLongOrNull()?.takeIf { it > (started ?: 0) }
        val since = run?.let { it.sinceMs?.let(::dayOf) ?: picked ?: started }
        edit {
            it.copy(
                strategy = info.strategy,
                timeframe = info.timeframe,
                // "unlimited" is that in any currency.
                stake = info.stakeAmount.takeIf { amount -> sameMoney || amount == "unlimited" }.orEmpty(),
                maxOpen = if (info.maxOpenTrades == 0) "" else info.maxOpenTrades.coerceAtLeast(-1).toString(),
                balance = if (sameMoney && balance > 0.0) plainNumber(balance) else "",
                range = if (since != null) DateRange.DATES else it.range,
                fromMs = since ?: it.fromMs,
                toMs = if (since != null) null else it.toMs,
                // To do what the bot does: it has its strategy's protections, and not what was tried here before.
                protections = run != null || it.protections,
                parameters = if (run != null) emptyMap() else it.parameters
            )
        }
        val notes = listOfNotNull(
            "${bot.name} trades in ${info.stakeCurrency} and this server in $here, so its amounts are left out.".takeIf { !sameMoney },
            "When ${bot.name} started isn't known, so pick the dates yourself.".takeIf { run != null && since == null },
            "It starts on the day you picked the last time. ${bot.name} has traded for longer.".takeIf { run != null && run.sinceMs == null && picked != null }
        )
        if (notes.isNotEmpty()) _state.update { it.copy(fillNote = notes.joinToString(" ")) }
        if (info.strategy.isBlank()) return
        _state.update { it.copy(filledFrom = FilledFrom(bot, info.strategy, pairs, takeParameters = run != null)) }
        checkBot()
    }

    /** Asks the bot it was filled in from, and the server, for the strategy as each has it now. */
    fun checkBot() {
        val from = _state.value.filledFrom ?: return
        filling?.cancel()
        _state.update { it.copy(filledFrom = from.copy(strategy = null, error = null)) }
        // The file on the server can have changed since the form was opened.
        loadStrategy()
        filling = viewModelScope.launch {
            val answer = try {
                from.copy(strategy = jobs.strategy(from.bot, from.strategyName), error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                from.copy(strategy = null, error = "${from.bot.name} didn't send its strategy, so it can't be compared.")
            }
            _state.update { it.copy(filledFrom = answer) }
            if (!answer.takeParameters || answer.strategy == null) return@launch
            loadingStrategy?.join()
            _state.update { now ->
                // Still to be taken, then: without the server's, there is nothing to put them in.
                if (now.strategy == null) return@update now
                val form = now.setup?.let { now.form.withParametersOf(answer, it, now.strategy) } ?: now.form
                now.copy(form = form, filledFrom = answer.copy(takeParameters = false))
            }
        }
    }

    /** Runs with the bot's parameters where the server's differ. */
    fun useBotsParameters() {
        val now = _state.value
        val from = now.filledFrom ?: return
        val form = now.form.withParametersOf(from, now.setup ?: return, now.strategy) ?: return
        edit { form }
    }

    fun start() {
        val server = _state.value.server ?: return
        if (!_state.value.canStart) return
        val comparing = filling?.isActive == true
        _state.update { it.copy(starting = true, startError = null) }
        viewModelScope.launch {
            // Its parameters can only be sent once it's known.
            loadingStrategy?.join()
            // Nor the bot's, which it's opened to run with.
            if (_state.value.filledFrom?.takeParameters == true) filling?.join()
            val ready = _state.value
            val setup = ready.setup
            if (serverId != server.id || setup == null) return@launch
            if (!ready.problems.none) {
                _state.update { it.copy(starting = false) }
                return@launch
            }
            if (comparing && ready.filledFrom?.takeParameters == true) {
                // It failed while it was waited for. Said once: the next Start is with the server's.
                val why = ready.filledFrom.error ?: ready.strategyError.orEmpty()
                _state.update { it.copy(starting = false, startError = "$why Start again to run with the server's parameters.") }
                return@launch
            }
            settings.putString(ViewStateKeys.backtestForm(server.id), json.encodeToString(BacktestForm.serializer(), ready.form))
            val bot = ready.filledFrom?.bot?.id
            if (bot != null && bot == forBot?.id && ready.form.range == DateRange.DATES) {
                // The day it was opened with is a run's, not one the user picked.
                ready.form.fromMs?.takeIf { it != forBot?.sinceMs?.let(::dayOf) }?.let { settings.putString(ViewStateKeys.backtestSince(bot), it.toString()) }
            }
            val error = try {
                // As it's saved now: its login can have been edited since.
                runner.start(bots.getBotById(server.id) ?: throw BacktestServerGoneException(), ready.form.toRequest(setup, ready.strategy, now()), bot)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "The server refused it."
            }
            if (serverId == server.id) _state.update { it.copy(starting = false, startError = error) }
        }
    }

    fun stop() {
        serverId?.let(runner::stop)
    }

    fun dismiss() {
        serverId?.let(runner::dismiss)
    }

    private fun loadStrategy() {
        loadingStrategy?.cancel()
        _state.update { it.copy(strategy = null, strategyError = null) }
        val server = _state.value.server ?: return
        val name = _state.value.form.strategy
        if (name.isBlank() || name !in _state.value.setup?.strategies.orEmpty()) return
        loadingStrategy = viewModelScope.launch {
            try {
                val strategy = jobs.strategy(server, name)
                _state.update { it.copy(strategy = strategy) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A browser says a cancelled request failed: it was asked again, and that one counts.
                ensureActive()
                _state.update { it.copy(strategyError = "The server couldn't load this strategy. Its log says why.") }
            }
        }
    }

    private fun saved(id: Long): BacktestForm = try {
        json.decodeFromString(BacktestForm.serializer(), settings.getString(ViewStateKeys.backtestForm(id), "{}"))
    } catch (_: IllegalArgumentException) {
        BacktestForm()
    }

    private companion object {
        /** How long a bot is waited for before the form does with what's known of it. */
        const val REFRESH_MS = 10_000L
        const val REFRESH_KNOWN_MS = 2_000L

        /** The UTC midnight before [ms]. */
        fun dayOf(ms: Long): Long = ms - ms.mod(86_400_000L)

        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        /** "1000", not "1000.0". */
        fun plainNumber(value: Double): String =
            if (value == kotlin.math.floor(value) && value < 1e15) value.toLong().toString() else value.toString()
    }
}
