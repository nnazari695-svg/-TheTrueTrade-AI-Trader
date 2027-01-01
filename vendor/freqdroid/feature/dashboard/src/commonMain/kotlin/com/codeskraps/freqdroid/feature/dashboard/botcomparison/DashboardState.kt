package com.codeskraps.freqdroid.feature.dashboard.botcomparison

import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.Trade

data class DashboardState(
    val openTrades: List<Trade> = emptyList(),
    val error: String? = null,
    val botStats: List<BotStats> = emptyList(),
    val isLoading: Boolean = true
)
