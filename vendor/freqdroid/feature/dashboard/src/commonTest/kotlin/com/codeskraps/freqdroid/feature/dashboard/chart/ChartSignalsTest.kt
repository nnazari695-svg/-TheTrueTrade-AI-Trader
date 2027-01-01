package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.feature.common.ui.TRADE_LONG_COLOR
import com.codeskraps.freqdroid.feature.common.ui.TRADE_SHORT_COLOR
import kotlin.test.Test
import kotlin.test.assertEquals

class ChartSignalsTest {

    private val candles = (0 until 4).map { Candle(timestamp = it * 60_000L, open = 10.0, high = 12.0, low = 9.0, close = 11.0 + it, volume = 1.0) }

    @Test
    fun signalCloseColumnsGiveThePrice() {
        val points = chartSignals(
            candles,
            mapOf(
                "_enter_long_signal_close" to listOf(null, 12.0, null, null),
                "enter_long" to listOf(0.0, 1.0, 0.0, 0.0),
                "_exit_long_signal_close" to listOf(null, null, null, 14.0),
            )
        )
        assertEquals(listOf(60_000L to 12.0, 180_000L to 14.0), points.map { it.xMs to it.y })
        assertEquals(listOf("triangle", "diamond"), points.map { it.shape })
        assertEquals(listOf(SIGNAL_ENTRY_COLOR, SIGNAL_EXIT_COLOR), points.map { it.color })
    }

    @Test
    fun withoutTheCloseColumnAFlagMarksTheCandleClose() {
        val points = chartSignals(candles, mapOf("enter_short" to listOf(0.0, 0.0, 1.0, null), "exit_short" to listOf(1.0, 0.0, 0.0, 0.0)))
        assertEquals(listOf(0L to 11.0, 120_000L to 13.0).sortedBy { it.first }, points.map { it.xMs to it.y }.sortedBy { it.first })
        assertEquals(setOf("triangleDown", "pin"), points.map { it.shape }.toSet())
    }

    @Test
    fun kindsFollowTheColumnsTheBotSends() {
        assertEquals(listOf(SignalKind.ENTER_LONG, SignalKind.EXIT_LONG), signalKinds(mapOf("enter_long" to emptyList(), "_exit_long_signal_close" to emptyList(), "rsi" to emptyList())))
        assertEquals(emptyList(), signalKinds(mapOf("rsi" to emptyList())))
    }

    @Test
    fun noSignalColourIsATradeColour() {
        val signals = setOf(SIGNAL_ENTRY_COLOR, SIGNAL_EXIT_COLOR).map { it.uppercase() }
        val trades = setOf(TRADE_LONG_COLOR, TRADE_SHORT_COLOR).map { it.uppercase() }
        assertEquals(emptyList(), signals.intersect(trades.toSet()).toList())
    }
}
