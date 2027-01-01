package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `/api/v1/daily` (also `/weekly`, `/monthly`): one row per period, newest first. */
@Serializable
data class DailyDto(
    val data: List<DailyRowDto> = emptyList()
)

@Serializable
data class DailyRowDto(
    val date: String = "",
    @SerialName("abs_profit") val absProfit: Double = 0.0,
    /** The balance at the period's start; missing on bots older than API 2.x's `starting_balance`. */
    @SerialName("starting_balance") val startingBalance: Double? = null,
    @SerialName("rel_profit") val relProfit: Double = 0.0,
    @SerialName("trade_count") val tradeCount: Int = 0
)
