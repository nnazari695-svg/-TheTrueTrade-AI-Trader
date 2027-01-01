package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class StatsRow(
    val label: String,
    val profitPct: Double,
    val profitAbs: Double,
    val count: Int
)

@Serializable
data class PerformanceStats(
    val performance: List<StatsRow> = emptyList(),
    val entries: List<StatsRow> = emptyList(),
    val exits: List<StatsRow> = emptyList(),
    val mixTags: List<StatsRow> = emptyList()
)
