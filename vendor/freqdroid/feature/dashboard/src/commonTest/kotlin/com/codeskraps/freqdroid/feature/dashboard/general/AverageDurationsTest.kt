package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.TradeDurationStat
import com.codeskraps.freqdroid.domain.model.TradeOutcome
import kotlin.test.Test
import kotlin.test.assertEquals

class AverageDurationsTest {

    private val stats = listOf(
        TradeDurationStat(1, isShort = false, TradeOutcome.WIN, count = 2, totalSeconds = 4 * 3600.0),
        TradeDurationStat(1, isShort = true, TradeOutcome.WIN, count = 1, totalSeconds = 600.0),
        TradeDurationStat(1, isShort = false, TradeOutcome.LOSS, count = 1, totalSeconds = 86_400.0),
        TradeDurationStat(2, isShort = false, TradeOutcome.WIN, count = 1, totalSeconds = 3600.0)
    )

    @Test
    fun weightsByTradeCountAcrossBotsAndDirections() {
        // (4 h + 10 min + 1 h) / 4 trades
        assertEquals(
            mapOf(TradeOutcome.WIN to (5 * 3600 + 600) * 1000L / 4, TradeOutcome.LOSS to 86_400_000L),
            averageDurations(stats, setOf(1, 2), TradeDirection.ALL)
        )
    }

    @Test
    fun followsTheBotsAndDirection() {
        assertEquals(mapOf(TradeOutcome.WIN to 600_000L), averageDurations(stats, setOf(1), TradeDirection.SHORT))
        assertEquals(mapOf(TradeOutcome.WIN to 3_600_000L), averageDurations(stats, setOf(2), TradeDirection.LONG))
        assertEquals(emptyMap(), averageDurations(stats, setOf(3), TradeDirection.ALL))
    }
}
