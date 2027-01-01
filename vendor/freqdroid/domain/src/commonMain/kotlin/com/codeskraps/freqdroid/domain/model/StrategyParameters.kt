package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

/**
 * A running strategy's hyperoptable parameters, from `GET /strategy/{name}` (API 2.47+,
 * FreqTrade 2026.2). FreqUI shows them as "Strategy parameters" on the bot's General tab.
 */
@Serializable
data class StrategyParameters(
    /** The strategy these belong to; blank when the bot is too old to report them. */
    val strategy: String = "",
    val params: List<StrategyParameter> = emptyList()
) {
    /** Grouped by space (buy, sell, protection…), spaces and names in alphabetical order, as FreqUI. */
    val bySpace: List<Pair<String, List<StrategyParameter>>>
        get() = params.groupBy { it.space }
            .toList()
            .sortedBy { it.first }
            .map { (space, list) -> space to list.sortedBy { it.name } }
}

@Serializable
data class StrategyParameter(
    val name: String,
    val space: String,
    /** FreqTrade's `param_type`: IntParameter, DecimalParameter, BooleanParameter… */
    val type: String,
    /** The current value, ready to show. */
    val value: String
)
