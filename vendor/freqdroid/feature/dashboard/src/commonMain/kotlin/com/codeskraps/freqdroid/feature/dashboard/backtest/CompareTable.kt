package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.ComparedFigures
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.formatDecimal
import com.codeskraps.freqdroid.feature.dashboard.general.Better

/** A figure of one column; [best] of its row's. */
internal data class CompareValue(val text: String, val best: Boolean = false)

/** One figure of every column, in their order. */
internal data class CompareRow(val label: String, val values: List<CompareValue>)

/** What the table reads of a column; [figures] null while they're on their way or couldn't be had. */
internal class CompareSource(
    val figures: ComparedFigures?,
    /** A backtest's report, whose figures are of the whole run; null for a bot, and for picked days. */
    val report: BacktestReport? = null
)

internal const val UNKNOWN = "–"

/** FreqTrade's "can't be said" for a ratio, and for the expectancy without a loss. */
private const val NOT_OPTIMAL = -100.0
private const val NO_LOSSES = 100.0

/**
 * The table. Percentages and ratios rather than amounts: the columns can have different balances and
 * currencies. A figure that can't be said is a dash and is never the best.
 */
internal fun compareRows(columns: List<CompareSource>): List<CompareRow> {
    fun row(label: String, better: Better, text: (Double) -> String, value: (CompareSource) -> Double?): CompareRow {
        val values = columns.map { c -> value(c)?.takeIf { it.isFinite() } }
        // By what's written: 1.371 isn't better than 1.369 when both read 1.37.
        val texts = values.map { it?.let(text) ?: UNKNOWN }
        val known = values.filterNotNull()
        val top = when (better) {
            Better.UP -> known.maxOrNull()
            Better.DOWN -> known.minOrNull()
            Better.NEITHER -> null
        }?.let(text)
        val differ = texts.filterIndexed { i, _ -> values[i] != null }.distinct().size > 1
        return CompareRow(label, texts.mapIndexed { i, t -> CompareValue(t, best = differ && values[i] != null && t == top) })
    }

    fun of(needsBalance: Boolean = false, value: (BotGeneralInfo) -> Double?): (CompareSource) -> Double? = { c ->
        c.figures?.takeIf { it.closedTrades > 0 && (!needsBalance || it.balance > 0.0) }?.info?.let(value)
    }
    fun ratio(value: (BotGeneralInfo) -> Double) = of(needsBalance = true) { info -> value(info).takeIf { it != NOT_OPTIMAL } }

    val percent = { v: Double -> "${fmt2(v)}%" }
    val count = { v: Double -> formatDecimal(v, 0) }
    val rows = listOf(
        // Nothing closed is no profit, not an unknown one.
        row("Profit", Better.UP, ::fmtSignedPct) { c ->
            c.figures?.takeIf { it.balance > 0.0 }?.let { if (it.closedTrades == 0) 0.0 else it.info.profitClosedRatio * 100.0 }
        },
        CompareRow("Amount", columns.map { c ->
            CompareValue(c.figures?.info?.let { "${fmtSignedMoney(it.profitClosedCoin, it.stakeCurrency)} ${it.stakeCurrency}".trim() } ?: UNKNOWN)
        }),
        row("Profit a year (CAGR)", Better.UP, ::fmtSignedPct, of(needsBalance = true) { it.cagr * 100.0 }),
        row("Max drawdown", Better.DOWN, percent, of(needsBalance = true) { it.maxDrawdownPct }),
        row("Win rate", Better.UP, percent, of { it.winrate * 100.0 }),
        // 0 without a loss: FreqTrade sends infinity, or nothing.
        row("Profit factor", Better.UP, ::fmt2, of { info -> info.profitFactor.takeIf { it > 0.0 || info.winningTrades == 0 } }),
        row("Average per trade", Better.UP, ::fmtSignedPct, of { it.profitClosedRatioMean * 100.0 }),
        row("Expectancy ratio", Better.UP, ::fmt2, of { info -> info.expectancyRatio.takeIf { it != NO_LOSSES } }),
        row("Sharpe", Better.UP, ::fmt2, ratio { it.sharpe }),
        row("Sortino", Better.UP, ::fmt2, ratio { it.sortino }),
        row("Calmar", Better.UP, ::fmt2, ratio { it.calmar }),
        row("SQN", Better.UP, ::fmt2, ratio { it.sqn }),
        row("Best day", Better.UP, ::fmtSignedPct) { it.figures?.bestDay },
        row("Worst day", Better.UP, ::fmtSignedPct) { it.figures?.worstDay },
        row("Closed trades", Better.NEITHER, count) { it.figures?.closedTrades?.toDouble() },
        CompareRow("Average duration", columns.map { c ->
            CompareValue(c.figures?.takeIf { it.closedTrades > 0 }?.info?.avgDuration?.substringBefore('.')?.ifBlank { null } ?: UNKNOWN)
        }),
        row("Market change", Better.NEITHER, ::fmtSignedPct) { it.report?.marketChange?.times(100.0) },
        CompareRow("Mean profit p-value", columns.map { c -> CompareValue(c.report?.pValue?.let(::pValueText) ?: UNKNOWN) })
    )
    return rows.filter { row -> row.values.any { it.text != UNKNOWN } }
}

/** A setting that isn't the same in every column: null where it isn't known or not used. */
internal data class SettingDifference(val name: String, val values: List<BacktestSetting?>)

/**
 * The settings that differ between [columns], in the first ones' order. A backtest without one another
 * has differs too; a bot doesn't say all of its own, so what it lacks is only unknown.
 *
 * @property columns each column's settings, and whether it's a backtest; null settings are left out.
 */
internal fun settingDifferences(columns: List<Pair<List<BacktestSetting>?, Boolean>>): List<SettingDifference> {
    val names = columns.flatMap { (settings, _) -> settings.orEmpty().map { it.name } }.distinct()
    return names.mapNotNull { name ->
        // The dates are over the table, and the days compared can be fewer.
        if (name == "Timerange") return@mapNotNull null
        val values = columns.map { (settings, _) -> settings?.firstOrNull { it.name == name } }
        val known = values.filterNotNull().map { it.value }.distinct()
        val missing = columns.indices.any { columns[it].second && columns[it].first != null && values[it] == null }
        if (known.size > 1 || missing) SettingDifference(name, values) else null
    }
}

/** What a bot says of its setup, named and written as a backtest's settings, so the two line up. */
internal fun botSettings(info: BotGeneralInfo): List<BacktestSetting> = buildList {
    fun add(name: String, value: String, isAmount: Boolean = false) {
        if (value.isNotBlank()) add(BacktestSetting(name, value, isAmount))
    }
    fun percent(ratio: Double) = "${formatDecimal(ratio * 100.0, 4)}%"
    fun onOff(value: Boolean) = if (value) "On" else "Off"
    add("Timeframe", info.timeframe)
    add("Trading mode", listOf(info.tradingMode, info.marginMode).filter { it.isNotBlank() }.joinToString(" "))
    val stake = info.stakeAmount.toDoubleOrNull()
    add("Stake", if (stake == null) info.stakeAmount else "${formatDecimal(stake, 8)} ${info.stakeCurrency}".trim(), stake != null)
    if (info.maxOpenTrades != 0) add("Max open trades", if (info.maxOpenTrades < 0) "No limit" else info.maxOpenTrades.toString())
    info.stoploss?.let {
        add("Stoploss", percent(it))
        add("Custom stoploss", onOff(info.useCustomStoploss))
        add("Trailing stop", onOff(info.trailingStop))
        if (info.trailingStop) {
            info.trailingStopPositive?.let { v -> add("Trailing stop, once positive", percent(v)) }
            info.trailingStopPositiveOffset?.let { v -> add("Trailing offset", percent(v)) }
            add("Trail only past the offset", onOff(info.trailingOnlyOffsetIsReached))
        }
    }
    add("ROI", info.roi.joinToString(", ") { (minutes, ratio) -> "${percent(ratio)} from $minutes min" })
}
