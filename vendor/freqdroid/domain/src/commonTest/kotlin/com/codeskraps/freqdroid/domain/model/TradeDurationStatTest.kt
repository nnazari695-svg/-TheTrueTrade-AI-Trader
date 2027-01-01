package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TradeDurationStatTest {

    private fun trade(
        id: Int,
        open: String,
        close: String?,
        profit: Double,
        isShort: Boolean = false,
        isOpen: Boolean = false
    ) = Trade(
        botId = 1, tradeId = id, pair = "BTC/USDT", stakeAmount = 100.0, amount = 1.0,
        openDate = open, closeDate = close, openRate = 1.0, closeRate = null, profitAbs = 0.0,
        profitRatio = profit, isOpen = isOpen, leverage = null, isShort = isShort, enterTag = null,
        exitReason = null
    )

    @Test
    fun splitsClosedTradesAsFreqTradesStats() {
        val stats = durationStatsOf(
            listOf(
                trade(1, "2026-12-04 10:00:00", "2026-12-04 11:00:00", 0.02),
                trade(2, "2026-12-04 10:00:00", "2026-12-04 13:00:00", 0.01),
                trade(3, "2026-12-03 10:00:00", "2026-12-04 10:00:00", -0.03),
                trade(4, "2026-12-04 10:00:00", "2026-12-04 10:30:00", 0.0),
                // Fractions and an offset, as some FreqTrade dates come.
                trade(5, "2026-12-04T10:00:00.250000+00:00", "2026-12-04T10:10:00", -0.01, isShort = true),
                trade(6, "2026-12-04 10:00:00", null, 0.05, isOpen = true),
                trade(7, "not a date", "2026-12-04 10:00:00", 0.05)
            )
        ).associate { Pair(it.isShort, it.outcome) to (it.count to it.totalSeconds) }

        assertEquals(
            mapOf(
                Pair(false, TradeOutcome.WIN) to (2 to 4 * 3600.0),
                Pair(false, TradeOutcome.LOSS) to (1 to 86_400.0),
                Pair(false, TradeOutcome.DRAW) to (1 to 1800.0),
                Pair(true, TradeOutcome.LOSS) to (1 to 600.0)
            ),
            stats
        )
    }
}
