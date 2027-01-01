package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation

/**
 * The strategy's entry and exit signals, drawn as FreqUI draws them: green entries, amber exits,
 * each kind its own shape. The colours are not the trades' (blue longs, purple shorts), so a
 * signal never reads as a trade. [columns] are FreqTrade's signal columns, newest name first.
 */
internal enum class SignalKind(
    val label: String,
    val columns: List<String>,
    val shape: String,
    val color: String,
) {
    ENTER_LONG("Long entry", listOf("enter_long", "buy"), "triangle", SIGNAL_ENTRY_COLOR),
    EXIT_LONG("Long exit", listOf("exit_long", "sell"), "diamond", SIGNAL_EXIT_COLOR),
    ENTER_SHORT("Short entry", listOf("enter_short"), "triangleDown", SIGNAL_ENTRY_COLOR),
    EXIT_SHORT("Short exit", listOf("exit_short"), "pin", SIGNAL_EXIT_COLOR);

    /** FreqTrade's `_<column>_signal_close`: the close on a signal candle, null elsewhere. */
    val closeColumns: List<String> get() = columns.map { "_${it}_signal_close" }
}

internal const val SIGNAL_ENTRY_COLOR = "#00FF26"
internal const val SIGNAL_EXIT_COLOR = "#FABA25"

/** Every column that carries a signal, to keep them out of the indicators the user can add. */
internal val SIGNAL_COLUMNS: Set<String> =
    SignalKind.entries.flatMap { it.columns + it.closeColumns }.toSet()

/** The signal kinds [indicatorData] has a column for, whether or not any candle fires. */
internal fun signalKinds(indicatorData: Map<String, List<Double?>>): List<SignalKind> =
    SignalKind.entries.filter { kind -> (kind.closeColumns + kind.columns).any { it in indicatorData } }

/**
 * A point at the close of each candle where a signal fires. FreqTrade's `_…_signal_close` column
 * gives the price; without it (an older bot, or the demo), a `1` in the signal column marks the
 * candle and the point goes on its close. [indicatorData]'s lists run with [candles].
 */
internal fun chartSignals(candles: List<Candle>, indicatorData: Map<String, List<Double?>>): List<ChartAnnotation.Point> =
    SignalKind.entries.flatMap { kind ->
        val close = kind.closeColumns.firstNotNullOfOrNull { indicatorData[it] }
        val flag = kind.columns.firstNotNullOfOrNull { indicatorData[it] }
        candles.indices.mapNotNull { i ->
            val price = close?.getOrNull(i)
                ?: if (close == null && flag?.getOrNull(i) == 1.0) candles[i].close else null
            price?.let {
                ChartAnnotation.Point(
                    xMs = candles[i].timestamp, y = it, size = 10f, shape = kind.shape, color = kind.color, label = null
                )
            }
        }
    }
