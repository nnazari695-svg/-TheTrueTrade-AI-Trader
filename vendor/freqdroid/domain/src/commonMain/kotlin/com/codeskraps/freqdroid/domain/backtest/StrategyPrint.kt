package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.BacktestParameterChoice
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * What tells one version of a strategy from another: enough to say whether a bot and a backtest ran the same.
 *
 * @property code its source's [codePrint], blank when it isn't known. The source itself is never kept.
 * @property parameters their values by name; null when the bot or server is too old to say.
 */
@Serializable
data class StrategyPrint(
    val strategy: String,
    val code: String = "",
    val parameters: Map<String, BacktestValue>? = null
)

/** This strategy as it runs with [changes] to its parameters. */
fun BacktestStrategy.print(changes: List<BacktestParameterChoice> = emptyList()): StrategyPrint {
    val changed = changes.associate { it.parameter.name to it.value }
    return StrategyPrint(
        strategy = name,
        code = code,
        parameters = parameters.takeIf { saysParameters }
            ?.mapNotNull { p -> (changed[p.name] ?: p.value)?.let { p.name to it } }?.toMap()
    )
}

/** A parameter that isn't the same on both sides; null on the side that hasn't got it. */
data class ParameterDifference(val name: String, val first: BacktestValue?, val second: BacktestValue?)

/**
 * How two strategies of the same name compare.
 *
 * @property sameCode null when it isn't known.
 * @property parameters the ones that differ; null when that isn't known.
 */
data class StrategyMatch(val sameCode: Boolean?, val parameters: List<ParameterDifference>?) {
    val isSame: Boolean get() = sameCode == true && parameters?.isEmpty() == true
}

fun StrategyPrint.compareTo(other: StrategyPrint): StrategyMatch {
    val mine = parameters
    val theirs = other.parameters
    return StrategyMatch(
        sameCode = if (code.isBlank() || other.code.isBlank()) null else code == other.code,
        parameters = if (mine == null || theirs == null) null else (mine.keys + theirs.keys)
            .filterNot { mine[it].isSameAs(theirs[it]) }
            .map { ParameterDifference(it, mine[it], theirs[it]) }
    )
}

/** Whether these are the same value, however it's written: 3 and 3.0 are, and 0.3 and 0.30000000000000004. */
fun BacktestValue?.isSameAs(other: BacktestValue?): Boolean {
    if (this == null || other == null) return this == null && other == null
    if (json == other.json) return true
    val number = json.toDoubleOrNull() ?: return false
    val others = other.json.toDoubleOrNull() ?: return false
    return abs(number - others) <= 1e-9 * maxOf(abs(number), abs(others))
}

/**
 * A short mark of a strategy's source: 64 bits of FNV-1a and its length. It only has to notice an edit, not
 * withstand a forger. How lines end, and blank space at a line's or the file's end, don't count: copying a file changes those.
 */
fun codePrint(source: String): String {
    val text = source.removePrefix("\uFEFF").lines().joinToString("\n") { it.trimEnd() }.trimEnd()
    if (text.isEmpty()) return ""
    val bytes = text.encodeToByteArray()
    var hash = 0xcbf29ce484222325uL
    bytes.forEach { hash = (hash xor (it.toInt() and 0xff).toULong()) * 0x100000001b3uL }
    return "${hash.toString(16).padStart(16, '0')}-${bytes.size}"
}
