package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.backtest.StrategyMatch
import com.codeskraps.freqdroid.domain.backtest.compareTo
import com.codeskraps.freqdroid.domain.backtest.isSameAs
import com.codeskraps.freqdroid.domain.backtest.print
import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import com.codeskraps.freqdroid.domain.model.Bot

/**
 * The trading bot the form was filled in from.
 *
 * @property strategy what it runs; null while it's asked, and with an [error].
 * @property pairs the ones it trades now; empty when that isn't known.
 * @property takeParameters it's to run with the bot's parameters, once they're known.
 */
data class FilledFrom(
    val bot: Bot,
    val strategyName: String,
    val pairs: List<String> = emptyList(),
    val strategy: BacktestStrategy? = null,
    val error: String? = null,
    val takeParameters: Boolean = false
)

/** Whether what the form would run is what the bot runs: the bot is first in [StrategyMatch.parameters]. */
internal fun FilledFrom.match(form: BacktestForm, setup: BacktestSetup, known: BacktestStrategy?): StrategyMatch? {
    if (strategy == null || known == null || known.name != strategyName) return null
    return strategy.print().compareTo(known.print(form.choices(setup, known)))
}

/** The bot's pairs the server has no candles of, on the timeframe it would run on: the backtest can't trade them. */
internal fun FilledFrom.pairsWithoutCandles(form: BacktestForm, setup: BacktestSetup, known: BacktestStrategy?): List<String> {
    val timeframe = form.runsOn(setup, known).ifBlank { return emptyList() }
    val stored = setup.candles.filter { it.timeframe == timeframe }.map { it.pair }.toSet()
    return pairs.filter { it !in stored }
}

/**
 * This form with the bot's parameters, those the server's version has too; null when that changes nothing or
 * the server doesn't take any.
 */
internal fun BacktestForm.withParametersOf(from: FilledFrom, setup: BacktestSetup, known: BacktestStrategy?): BacktestForm? {
    if (!setup.takesParameters || known == null) return null
    val differ = from.match(this, setup, known)?.parameters.orEmpty().associateBy { it.name }
    val news = known.parameters.mapNotNull { p ->
        val text = differ[p.name]?.first?.let { p.written(it) } ?: return@mapNotNull null
        p to text
    }
    if (news.isEmpty()) return null
    val changed = news.fold(parameters) { all, (p, text) -> if (text == p.own) all - p.name else all + (p.name to text) }
    return copy(parameters = changed)
}

/** [value] as [BacktestForm.parameters] would have it; null when it can't be one of this parameter. */
private fun BacktestParameter.written(value: BacktestValue): String? {
    if (value.isSameAs(this.value)) return own
    options?.let { all -> return all.firstOrNull { it.isSameAs(value) }?.json }
    val number = value.json.toDoubleOrNull() ?: return null
    return if (type.isWhole) number.toLong().takeIf { it.toDouble() == number }?.toString() else value.json
}
