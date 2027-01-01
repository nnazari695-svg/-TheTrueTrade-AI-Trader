package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.StrategyPrint
import com.codeskraps.freqdroid.domain.backtest.isSameAs
import com.codeskraps.freqdroid.domain.model.BacktestSetting

/**
 * The strategy of a column, as far as it's known.
 *
 * @property print null when it couldn't be had.
 * @property asItRan it's what the column's trades were made with, or the bot's own. False: the server's version of
 *   today, for a backtest FreqDroid didn't start; its file can have changed since.
 */
internal data class ColumnStrategy(val print: StrategyPrint?, val asItRan: Boolean)

/**
 * What's said of the columns' strategies.
 *
 * @property differences the code, as version A, B…, and each parameter that isn't the same.
 * @property warnings what makes the figures compare different things.
 */
internal data class StrategyComparison(
    val differences: List<SettingDifference> = emptyList(),
    val warnings: List<String> = emptyList(),
    val notes: List<String> = emptyList()
)

/**
 * Only columns that ran a strategy of the same name are compared: that two others differ is no news.
 *
 * @property names the columns' names, for the notes.
 */
internal fun compareStrategies(columns: List<CompareColumn>, names: List<String>): StrategyComparison {
    // The groups that share a strategy, by their places. One that failed to open has nothing to compare.
    val groups = columns.indices.filter { columns[it].error == null && columns[it].strategy.isNotBlank() }
        .groupBy { columns[it].strategy }.filterValues { it.size > 1 }
    if (groups.isEmpty()) return StrategyComparison()
    val places = groups.values.flatten().sorted()
    if (places.any { columns[it].ran == null }) return StrategyComparison(notes = listOf("Comparing the strategies' code and parameters…"))

    fun print(i: Int) = columns[i].ran?.print
    fun code(i: Int) = print(i)?.code?.ifBlank { null }
    fun listed(of: List<Int>) = of.map { names[it] }.distinct().joinToString(", ")

    val differentCode = groups.filterValues { group -> group.mapNotNull(::code).distinct().size > 1 }
    val differences = buildList {
        if (differentCode.isNotEmpty()) {
            val versions = places.mapNotNull(::code).distinct()
            add(SettingDifference("Strategy code", columns.indices.map { i ->
                if (i !in places) null else code(i)?.let { BacktestSetting("Strategy code", "Version ${'A' + versions.indexOf(it)}") }
            }))
        }
        val parameters = groups.values.flatMap { group ->
            val known = group.mapNotNull { print(it)?.parameters }
            known.flatMap { it.keys }.distinct().filter { name -> known.any { !it[name].isSameAs(known.first()[name]) } }
        }.distinct()
        parameters.forEach { name ->
            val values = places.mapNotNull { print(it)?.parameters?.get(name) }
            add(SettingDifference(name, columns.indices.map { i ->
                if (i !in places) null else print(i)?.parameters?.get(name)?.let { value ->
                    // The same value reads the same: 0.3 as it was typed is the strategy's 0.30.
                    BacktestSetting(name, values.filter { it.isSameAs(value) }.maxBy { it.text.length }.text)
                }
            }))
        }
    }
    val unknownCode = places.filter { code(it) == null }
    val unknownParameters = places.filter { print(it)?.parameters == null }
    val today = places.filter { columns[it].ran?.asItRan == false && print(it) != null }
    return StrategyComparison(
        differences = differences,
        warnings = differentCode.map { (name, group) ->
            if (group.all { columns[it].ran?.asItRan == true }) "$name isn't the same code in every column, so the figures compare different versions of it."
            else "$name may not have been the same code in every column: what the server has now isn't."
        },
        notes = buildList {
            if (differences.isEmpty() && unknownCode.isEmpty() && unknownParameters.isEmpty()) add("The strategy's code and parameters are the same. Files it imports aren't compared.")
            if (unknownCode.isNotEmpty()) add("The strategy's code isn't known for ${listed(unknownCode)}, so it isn't compared.")
            val only = unknownParameters - unknownCode.toSet()
            if (only.isNotEmpty()) add("The strategy's parameters aren't known for ${listed(only)}, so they aren't compared.")
            if (today.isNotEmpty()) add(
                "For backtests FreqDroid didn't start (${listed(today)}), code and parameters are the server's of today. They can have changed since."
            )
        }
    )
}
