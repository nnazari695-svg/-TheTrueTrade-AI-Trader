package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * /performance, /entries, /exits and /mix_tags rows (FreqTrade's __BaseStatsModel).
 *
 * Read profit_ratio, not profit_pct: upstream computed profit_pct wrongly for aggregated
 * mix_tags until develop commit 291ba9b (Oct 2026), and profit_ratio is the value the
 * percentages are derived from anyway. profit_pct stays as a fallback for bots that predate
 * profit_ratio on these endpoints.
 */

@Serializable
data class PerformanceEntryDto(
    @SerialName("pair") val pair: String = "",
    @SerialName("profit_ratio") val profitRatio: Double? = null,
    @SerialName("profit_pct") val profitPct: Double = 0.0,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    @SerialName("count") val count: Int = 0
) {
    val profitPercent: Double get() = profitPercent(profitRatio, profitPct)
}

@Serializable
data class EntryStatsDto(
    @SerialName("enter_tag") val enterTag: String = "",
    @SerialName("profit_ratio") val profitRatio: Double? = null,
    @SerialName("profit_pct") val profitPct: Double = 0.0,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    @SerialName("count") val count: Int = 0
) {
    val profitPercent: Double get() = profitPercent(profitRatio, profitPct)
}

@Serializable
data class ExitStatsDto(
    @SerialName("exit_reason") val exitReason: String = "",
    @SerialName("profit_ratio") val profitRatio: Double? = null,
    @SerialName("profit_pct") val profitPct: Double = 0.0,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    @SerialName("count") val count: Int = 0
) {
    val profitPercent: Double get() = profitPercent(profitRatio, profitPct)
}

@Serializable
data class MixTagStatsDto(
    @SerialName("mix_tag") val mixTag: String = "",
    @SerialName("profit_ratio") val profitRatio: Double? = null,
    @SerialName("profit_pct") val profitPct: Double = 0.0,
    @SerialName("profit_abs") val profitAbs: Double = 0.0,
    @SerialName("count") val count: Int = 0
) {
    val profitPercent: Double get() = profitPercent(profitRatio, profitPct)
}

/** Percent for display: profit_ratio × 100, or profit_pct when the bot sends no ratio. */
internal fun profitPercent(profitRatio: Double?, profitPct: Double): Double =
    profitRatio?.takeIf { it.isFinite() }?.times(100.0) ?: profitPct
