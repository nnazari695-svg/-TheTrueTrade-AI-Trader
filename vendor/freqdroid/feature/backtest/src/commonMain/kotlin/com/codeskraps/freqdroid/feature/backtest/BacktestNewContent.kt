package com.codeskraps.freqdroid.feature.backtest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.backtest.BacktestProgress
import com.codeskraps.freqdroid.domain.backtest.StrategyMatch
import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SheetButton

/** Runs a backtest on a server: what, over which candles and with how much. It's followed here and in the Backtest tab. */
@Composable
fun BacktestNewContent(route: AppRoute.BacktestNew) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<BacktestNewViewModel>()
    LaunchedEffect(route) { viewModel.open(route.serverId, route.botId, route.fromMs) }
    val state by viewModel.state.collectAsState()

    ProvideChrome(ScreenChrome(title = "New backtest", subtitle = state.server?.name))

    val setup = state.setup
    if (setup == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            val error = state.loadError
            if (error == null) {
                FreqDroidSpinner()
                Note("Asking the server for its strategies…")
            } else {
                Text("Couldn't get the server's strategies", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onClick = viewModel::load) { Text("Retry") }
            }
        }
        return
    }

    // Not a form full of red before anything was tried.
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Form(state, setup, state.problems.takeIf { tried } ?: FormProblems(), viewModel)
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.progress?.let { progress ->
                BacktestProgressView(progress, state.bots.names, onStop = viewModel::stop, onDismiss = viewModel::dismiss, onOpen = { route ->
                    viewModel.dismiss()
                    // In the form's place: back from a result is what the form was opened from.
                    navigator.pop()
                    navigator.push(route)
                })
            }
            val error = state.startError ?: "Something above needs a look.".takeIf { tried && !state.problems.none }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            SheetButton(
                text = "Start backtest",
                isLoading = state.starting,
                enabled = state.progress !is BacktestProgress.Running,
                onClick = {
                    tried = true
                    viewModel.start()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(state: BacktestNewState, setup: BacktestSetup, problems: FormProblems, viewModel: BacktestNewViewModel) {
    val navigator = LocalAppNavigator.current
    val form = state.form
    if (state.bots.isNotEmpty()) FillFromBot(state, viewModel)
    if (state.asksBot) Note("Asking the bot for its setup…")
    state.fillNote?.let { Note(it) }
    state.filledFrom?.let { BotCheck(it, state, setup, viewModel) }
    Section("Strategy") {
        ChoiceField(
            label = "Strategy", value = form.strategy, options = setup.strategies.map { it to it },
            // A name from a bot or an earlier run that's not here is said at once.
            error = problems.fields[FormField.STRATEGY] ?: state.problems.fields[FormField.STRATEGY]?.takeIf { form.strategy.isNotBlank() } ?: state.strategyError,
            note = if (setup.strategies.isEmpty()) "This server has no strategies in its folder." else null
        ) { viewModel.edit { f -> f.copy(strategy = it) } }
        val own = setup.timeframe.ifBlank { state.strategy?.timeframe.orEmpty() }
        val main = timeframeMinutes(form.runsOn(setup, state.strategy))
        SideBySide {
            ChoiceField(
                label = "Timeframe", value = form.timeframe, shown = form.timeframe.ifBlank { own.ifBlank { "Strategy's" } },
                note = if (form.timeframe.isNotBlank() || own.isBlank()) null else if (setup.timeframe.isBlank()) "The strategy's" else "The server's",
                options = listOf("" to if (setup.timeframe.isBlank()) "The strategy's" else "The server's") + setup.timeframes.map { it to it },
                // Only said: the server may have got them since it was asked.
                error = form.timeframeWithoutCandles(setup, state.strategy)?.let { "The server has no $it candles. Pick another, or download them below." },
                modifier = Modifier.weight(1f)
            ) { viewModel.edit { f -> f.copy(timeframe = it) } }
            ChoiceField(
                label = "Detail timeframe", value = form.detail, shown = form.detail.ifBlank { "None" },
                options = listOf("" to "None") + setup.timeframes.filter { main == null || (timeframeMinutes(it) ?: 0) < main }.map { it to it },
                error = problems.fields[FormField.DETAIL], modifier = Modifier.weight(1f)
            ) { viewModel.edit { f -> f.copy(detail = it) } }
        }
        Note(
            if (setup.timeframes.isEmpty()) "The server has no candles yet: download some first, below."
            else "A detail timeframe looks inside each candle for what was reached first. It takes longer."
        )
    }
    Section("Candles") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateRange.entries.forEach { range ->
                FilterChip(selected = form.range == range, onClick = { viewModel.edit { it.copy(range = range) } }, label = { Text(range.label) })
            }
        }
        if (form.range == DateRange.DATES) {
            SideBySide {
                DateField("From", form.fromMs, "First candle", Modifier.weight(1f)) { viewModel.edit { f -> f.copy(fromMs = it) } }
                DateField("Up to", form.toMs, "Last candle", Modifier.weight(1f)) { viewModel.edit { f -> f.copy(toMs = it) } }
            }
            problems.fields[FormField.DATES]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
        Note(
            (if (form.range == DateRange.DATES) "It stops as the last day begins (UTC). " else "") +
                "The candles and the pairs are the ones on the server."
        )
        state.server?.let { server -> TextButton(onClick = { navigator.push(AppRoute.BacktestCandles(server.id)) }) { Text("Download candles") } }
    }
    Section("Money") {
        val currency = setup.stakeCurrency
        // Nothing under a filled-in one: it would read as if the figure was the server's.
        fun server(typed: String, value: String) = when {
            typed.isNotBlank() -> " "
            value.isBlank() -> "The server's"
            else -> "The server's: $value"
        }
        NumberField("Starting balance", form.balance, server(form.balance, ""), currency, problems.fields[FormField.BALANCE]) {
            viewModel.edit { f -> f.copy(balance = it) }
        }
        SideBySide {
            NumberField("Stake", form.stake, server(form.stake, setup.stakeAmount), currency, problems.fields[FormField.STAKE], Modifier.weight(1f), words = true) {
                viewModel.edit { f -> f.copy(stake = it) }
            }
            val open = when {
                setup.maxOpenTrades == 0 -> ""
                setup.maxOpenTrades < 0 -> "no limit"
                else -> setup.maxOpenTrades.toString()
            }
            NumberField("Max trades", form.maxOpen, server(form.maxOpen, open), "", problems.fields[FormField.MAX_OPEN], Modifier.weight(1f), words = true) {
                viewModel.edit { f -> f.copy(maxOpen = it) }
            }
        }
        Note("A stake can be “unlimited”, and -1 is no limit on open trades.")
    }
    val parameters = state.strategy?.parameters.orEmpty()
    if (setup.takesParameters && parameters.isNotEmpty()) Parameters(parameters, form, problems, viewModel)
    Section("Options") {
        SwitchRow("Protections", "Use the strategy's protections, as a bot does.", form.protections) { viewModel.edit { f -> f.copy(protections = it) } }
        SwitchRow(
            "Reuse a result", "If the very same backtest, with an end date, ran in the last day, show that one.", form.reuse
        ) { viewModel.edit { f -> f.copy(reuse = it) } }
    }
}

/** Copies a trading bot's strategy, timeframe and money into the form. */
@Composable
private fun FillFromBot(state: BacktestNewState, viewModel: BacktestNewViewModel) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Fill in from a bot") }
    if (open) ChoiceSheet("Fill in from a bot", state.bots.map { it.id.toString() to it.name }, selected = null, onDismiss = { open = false }) { id ->
        open = false
        state.bots.firstOrNull { it.id.toString() == id }?.let(viewModel::fillFrom)
    }
}

/** Whether the bot it was filled in from runs the strategy the server would. */
@Composable
private fun BotCheck(from: FilledFrom, state: BacktestNewState, setup: BacktestSetup, viewModel: BacktestNewViewModel) {
    // The server hasn't got it, or can't load it: the strategy's field says so.
    if (from.strategyName !in setup.strategies) return
    if (state.strategyError != null) {
        if (from.takeParameters) TextButton(onClick = viewModel::checkBot) { Text("Ask again, to run with ${from.bot.name}'s parameters") }
        return
    }
    Section("Same as ${from.bot.name}?") {
        val match = from.match(state.form, setup, state.strategy)
        when {
            from.error != null && from.takeParameters -> {
                Text("${from.error} It would run with the server's parameters.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::checkBot) { Text("Check again") }
            }
            from.error != null -> {
                Note(from.error)
                TextButton(onClick = viewModel::checkBot) { Text("Check again") }
            }
            match == null -> Note("Comparing the strategies…")
            else -> MatchRows(match, from, state, setup, viewModel)
        }
        val missing = from.pairsWithoutCandles(state.form, setup, state.strategy)
        if (missing.isNotEmpty()) {
            val timeframe = state.form.runsOn(setup, state.strategy)
            Note("The server has no $timeframe candles of ${few(missing)}, which ${from.bot.name} trades.")
        }
    }
}

@Composable
private fun MatchRows(match: StrategyMatch, from: FilledFrom, state: BacktestNewState, setup: BacktestSetup, viewModel: BacktestNewViewModel) {
    CheckRow("Code", match.sameCode, "Different")
    if (match.sameCode == false) Text(
        "The server has another version of ${from.strategyName}, so the backtest won't show how ${from.bot.name}'s does.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
    )
    val differ = match.parameters
    CheckRow("Parameters", differ?.isEmpty(), "${differ?.size} ${if (differ?.size == 1) "differs" else "differ"}")
    differ.orEmpty().forEach { Note("${it.name}: ${from.bot.name} ${it.first?.text ?: "hasn't got it"}, the backtest ${it.second?.text ?: "hasn't got it"}") }
    // A hyperopt file or a config sets those over the code, and the server doesn't say them before a run.
    Note("Not checked: files the strategy imports, and an ROI, stoploss or trailing stop set outside its code. After the run, Compare shows whether ROI and stops differ.")
    if (differ.isNullOrEmpty()) return
    if (!setup.takesParameters) Note("This server's FreqTrade can't run with other parameters than its own.")
    else if (state.form.withParametersOf(from, setup, state.strategy) != null) {
        TextButton(onClick = viewModel::useBotsParameters) { Text("Use ${from.bot.name}'s parameters") }
    }
}

/** [same]: null when it isn't known. */
@Composable
private fun CheckRow(name: String, same: Boolean?, different: String) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Text(
        when (same) { true -> "Same"; false -> different; null -> "Not known" },
        style = MaterialTheme.typography.bodyMedium,
        color = when (same) {
            true -> MaterialTheme.colorScheme.primary
            false -> MaterialTheme.colorScheme.error
            null -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}

/** The first few of [names], and how many more. */
private fun few(names: List<String>): String =
    if (names.size <= 5) names.joinToString(", ") else "${names.take(4).joinToString(", ")} and ${names.size - 4} more"

/** The strategy's own parameters, folded until asked for: most runs leave them alone. */
@Composable
private fun Parameters(parameters: List<BacktestParameter>, form: BacktestForm, problems: FormProblems, viewModel: BacktestNewViewModel) {
    var open by rememberSaveable(form.strategy) { mutableStateOf(false) }
    val changed = parameters.count { p -> form.parameters[p.name].let { !it.isNullOrBlank() && it != p.own } }
    Card(Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide" else "Show") { open = !open }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Parameters", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Note(if (changed == 0) "The strategy's" else "$changed changed")
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        // A wrong one is never folded away.
        if (open || problems.parameters.isNotEmpty()) Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            parameters.groupBy { it.space }.forEach { (space, all) ->
                Text(space.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge)
                all.forEach { p ->
                    fun set(text: String) = viewModel.edit { f ->
                        f.copy(parameters = if (text.isBlank() || text == p.own) f.parameters - p.name else f.parameters + (p.name to text))
                    }
                    val now = form.parameters[p.name].orEmpty()
                    val own = p.value?.text ?: "–"
                    val options = p.options
                    if (options != null) {
                        val picked = now.ifBlank { p.own.orEmpty() }
                        ChoiceField(
                            p.name, picked, options.map { it.json to it.text }, error = problems.parameters[p.name],
                            shown = options.firstOrNull { it.json == picked }?.text ?: own
                        ) { set(it) }
                    } else {
                        val range = if (p.low.isNotBlank() && p.high.isNotBlank()) "$own (${p.low} to ${p.high})" else own
                        NumberField(p.name, now, range, "", problems.parameters[p.name]) { set(it) }
                    }
                }
            }
        }
    }
}

/** [server]: what it is when left empty. [words]: it takes more than digits ("unlimited", "-1"). */
@Composable
private fun NumberField(
    label: String, value: String, server: String, unit: String, error: String?, modifier: Modifier = Modifier, words: Boolean = false, onChange: (String) -> Unit
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(label, maxLines = 1) },
    // Under the field, not in it: a placeholder only shows while it has the focus.
    supportingText = { Text(error ?: server) },
    isError = error != null,
    suffix = if (unit.isBlank()) null else ({ Text(unit) }),
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = if (words) KeyboardType.Ascii else KeyboardType.Decimal),
    modifier = modifier.fillMaxWidth()
)

@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Note(note)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** [options]: value to what's written. */
@Composable
private fun ChoiceField(
    label: String, value: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier.fillMaxWidth(),
    shown: String = value, error: String? = null, note: String? = null, onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    TapField(label, shown, modifier, error, note) { if (options.isNotEmpty()) open = true }
    if (open) ChoiceSheet(label, options, value, onDismiss = { open = false }) {
        open = false
        onPick(it)
    }
}
