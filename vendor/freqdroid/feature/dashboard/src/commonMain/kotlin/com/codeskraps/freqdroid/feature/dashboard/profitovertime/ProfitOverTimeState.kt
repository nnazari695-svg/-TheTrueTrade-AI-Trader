package com.codeskraps.freqdroid.feature.dashboard.profitovertime

import com.codeskraps.freqdroid.feature.common.util.BucketMode
import com.codeskraps.freqdroid.feature.common.util.BucketPeriod
import com.codeskraps.freqdroid.feature.common.util.ProfitBucket

data class ProfitOverTimeState(
    val period: BucketPeriod = BucketPeriod.DAY,
    val mode: BucketMode = BucketMode.ABSOLUTE,
    val buckets: List<ProfitBucket> = emptyList(),
    val isLoading: Boolean = true
) {
    val hasTrades: Boolean get() = buckets.any { it.tradeCount > 0 }
}
