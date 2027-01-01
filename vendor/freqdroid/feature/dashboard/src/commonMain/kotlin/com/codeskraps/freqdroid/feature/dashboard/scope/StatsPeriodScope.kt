package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.inPeriod
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * The trades the Stats period keeps: closed in it, and open ones only while it runs to now.
 * A rolling period ("the last 3 months") is measured from when the trades or the period change.
 */
internal fun Flow<List<Trade>>.inStatsPeriod(period: Flow<StatsPeriod>): Flow<List<Trade>> =
    combine(this, period) { trades, p -> trades.inPeriod(p, currentTimeMillis()) }
