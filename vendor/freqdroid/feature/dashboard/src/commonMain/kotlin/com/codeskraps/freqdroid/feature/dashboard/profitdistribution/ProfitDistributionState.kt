package com.codeskraps.freqdroid.feature.dashboard.profitdistribution

import com.codeskraps.freqdroid.feature.common.util.BucketMode

val BIN_SIZES = listOf(10, 15, 20, 25, 50)

data class ProfitDistributionState(
    /** Profit in stake currency ([BucketMode.ABSOLUTE]) or in % of the stake; bins and averages are in it. */
    val mode: BucketMode = BucketMode.RELATIVE,
    val bins: List<DistributionBin> = emptyList(),
    /** The bar count asked for; the bars come out near it ([binProfits]). */
    val binSize: Int = 10,
    /** Mean profit of the winning trades, and of the losing ones; null without any. */
    val averageWin: Double? = null,
    val averageLoss: Double? = null,
    val isLoading: Boolean = true
)
