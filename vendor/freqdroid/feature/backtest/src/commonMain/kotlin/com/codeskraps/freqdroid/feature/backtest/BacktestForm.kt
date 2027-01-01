package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestParameterChoice
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import com.codeskraps.freqdroid.feature.common.util.utcDateParts
import kotlinx.serialization.Serializable

/** Which candles to run over. [days]: back from today. */
enum class DateRange(val label: String, val days: Int? = null) {
    MONTH("30 days", 30), QUARTER("90 days", 90), YEAR("1 year", 365), ALL("All"), DATES("Dates")
}

/**
 * The run form as it's filled in, kept per server. Blank texts leave it to the server's config or the strategy.
 *
 * @property fromMs for [DateRange.DATES], a UTC midnight; null for the first candle there is.
 * @property toMs the same for the end, that day not included; null for the last candle.
 * @property parameters the strategy's, by name, that differ from its own value: a number as typed, a choice as its JSON.
 */
@Serializable
data class BacktestForm(
    val strategy: String = "",
    val timeframe: String = "",
    val detail: String = "",
    val range: DateRange = DateRange.QUARTER,
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val balance: String = "",
    val stake: String = "",
    val maxOpen: String = "",
    val protections: Boolean = false,
    val reuse: Boolean = true,
    val parameters: Map<String, String> = emptyMap()
)

enum class FormField { STRATEGY, DETAIL, DATES, BALANCE, STAKE, MAX_OPEN }

/** What stops the form from running. */
data class FormProblems(val fields: Map<FormField, String> = emptyMap(), val parameters: Map<String, String> = emptyMap()) {
    val none: Boolean get() = fields.isEmpty() && parameters.isEmpty()
}

private const val DAY_MS = 86_400_000L
private const val UNLIMITED = "unlimited"

/** "12.5" or "12,5". */
private fun String.number(): Double? = trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

/** The timeframe it would run on: the form's, else the server's, else the strategy's; blank when it isn't known yet. */
internal fun BacktestForm.runsOn(setup: BacktestSetup, strategy: BacktestStrategy?): String =
    timeframe.ifBlank { setup.timeframe }.ifBlank { strategy?.timeframe.orEmpty() }

/**
 * The timeframe it would run on when the server has candles, but none of that one: FreqTrade then fails with "No data
 * found". Null when it can run or that isn't known yet, and on a server without any candles, which the form says apart.
 */
internal fun BacktestForm.timeframeWithoutCandles(setup: BacktestSetup, strategy: BacktestStrategy?): String? =
    runsOn(setup, strategy).takeIf { it.isNotBlank() && setup.timeframes.isNotEmpty() && it !in setup.timeframes }

internal fun BacktestForm.problems(setup: BacktestSetup, known: BacktestStrategy?): FormProblems {
    val fields = buildMap {
        when {
            strategy.isBlank() -> put(FormField.STRATEGY, "Pick a strategy")
            strategy !in setup.strategies -> put(FormField.STRATEGY, "This server has no strategy with this name")
        }
        val main = runsOn(setup, known)
        val mainMinutes = timeframeMinutes(main)
        val detailMinutes = timeframeMinutes(detail)
        if (mainMinutes != null && detailMinutes != null && detailMinutes >= mainMinutes) put(FormField.DETAIL, "Has to be shorter than $main")
        if (range == DateRange.DATES) {
            if (fromMs == null && toMs == null) put(FormField.DATES, "Pick a start or an end")
            else if (fromMs != null && toMs != null && fromMs >= toMs) put(FormField.DATES, "The end has to be after the start")
        }
        if (balance.isNotBlank() && (balance.number() ?: 0.0) <= 0.0) put(FormField.BALANCE, "An amount above 0")
        if (stake.isNotBlank() && !stake.trim().equals(UNLIMITED, ignoreCase = true) && (stake.number() ?: 0.0) <= 0.0) {
            put(FormField.STAKE, "An amount above 0, or “unlimited”")
        }
        if (maxOpen.isNotBlank() && (maxOpen.trim().toIntOrNull() ?: 0).let { it == 0 || it < -1 }) {
            put(FormField.MAX_OPEN, "A whole number, or -1 for no limit")
        }
    }
    val wrong = changes(setup, known).filter { (p, text) -> p.read(text) == null }
        .associate { (p, _) -> p.name to if (p.options != null) "Not one of its values any more" else if (p.type.isWhole) "A whole number" else "A number" }
    return FormProblems(fields, wrong)
}

/** What the server is asked for; only of a form without [problems]. */
internal fun BacktestForm.toRequest(setup: BacktestSetup, known: BacktestStrategy?, nowMs: Long): BacktestRequest = BacktestRequest(
    strategy = strategy,
    timerange = timerange(nowMs),
    timeframe = timeframe.ifBlank { null },
    timeframeDetail = detail.ifBlank { null },
    maxOpenTrades = maxOpen.trim().toIntOrNull(),
    stakeAmount = stake.trim().ifBlank { null }?.let { text ->
        if (text.equals(UNLIMITED, ignoreCase = true)) UNLIMITED else text.replace(',', '.')
    },
    startingBalance = balance.number(),
    protections = protections,
    reuse = reuse,
    parameters = choices(setup, known)
)

/** The changed parameters as they'd be sent, without those that can't be. */
internal fun BacktestForm.choices(setup: BacktestSetup, known: BacktestStrategy?): List<BacktestParameterChoice> =
    changes(setup, known).mapNotNull { (p, text) -> p.read(text)?.let { BacktestParameterChoice(p, it) } }

/** FreqTrade's "20260101-20260201"; the end is a midnight, so that day isn't in it. */
internal fun BacktestForm.timerange(nowMs: Long): String = range.timerange(fromMs, toMs, nowMs)

internal fun DateRange.timerange(fromMs: Long?, toMs: Long?, nowMs: Long): String = when (this) {
    DateRange.ALL -> ""
    DateRange.DATES -> "${fromMs?.let(::compactDate).orEmpty()}-${toMs?.let(::compactDate).orEmpty()}"
    else -> "${compactDate(nowMs - (days ?: 0) * DAY_MS)}-"
}

private fun compactDate(ms: Long): String {
    val d = utcDateParts(ms)
    return "${d.year}${d.month.toString().padStart(2, '0')}${d.day.toString().padStart(2, '0')}"
}

/** The parameters set to something else than the strategy's own value, on a server that takes them. */
private fun BacktestForm.changes(setup: BacktestSetup, known: BacktestStrategy?): List<Pair<BacktestParameter, String>> {
    if (!setup.takesParameters || known?.name != strategy) return emptyList()
    return known.parameters.mapNotNull { p ->
        parameters[p.name]?.takeIf { it.isNotBlank() && it != p.own }?.let { p to it }
    }
}

/** The strategy's own value, as [BacktestForm.parameters] would have it. */
internal val BacktestParameter.own: String? get() = if (options != null) value?.json else value?.text

/** [text] as a value of this parameter; null when it can't be one. */
private fun BacktestParameter.read(text: String): BacktestValue? = when {
    options != null -> options?.firstOrNull { it.json == text }
    type.isWhole -> text.trim().toLongOrNull()?.toString()?.let { BacktestValue(it, it) }
    else -> text.number()?.let { BacktestValue(text, it.toString()) }
}
