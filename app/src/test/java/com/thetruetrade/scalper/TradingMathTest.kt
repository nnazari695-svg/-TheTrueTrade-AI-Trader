package com.thetruetrade.scalper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TradingMathTest {
    @Test
    fun flatMarketRsiIsNeutral() {
        assertEquals(50.0, rsi(List(15) { 100.0 }), 0.000001)
    }

    @Test
    fun risingMarketRsiIsOneHundred() {
        assertEquals(100.0, rsi((0..14).map { 100.0 + it }), 0.000001)
    }

    @Test
    fun fallingMarketRsiIsZero() {
        assertEquals(0.0, rsi((0..14).map { 100.0 - it }), 0.000001)
    }

    @Test
    fun wilderRsiUsesAllAvailableHistoryRatherThanOnlyLastFourteenChanges() {
        val values = (0..28).map { if (it % 2 == 0) 100.0 else 101.0 }
        val result = rsi(values)
        assertTrue(result in 0.0..100.0)
        assertTrue(result != 50.0)
    }

    @Test
    fun atrUsesPreviousCloseForEveryTrueRangeIncludingFirstWindowBar() {
        val candles = listOf(
            Candle(60, 100.0, 101.0, 99.0, 100.0, 1.0),
            Candle(120, 110.0, 112.0, 109.0, 111.0, 1.0),
            Candle(180, 111.0, 113.0, 110.0, 112.0, 1.0)
        )
        assertEquals(7.5, averageTrueRange(candles, 2)!!, 0.000001)
    }

    @Test
    fun quantityRespectsConfiguredRisk() {
        val quantity = calculateDemoQuantity(
            balanceUsdt = 1000.0,
            riskPercent = 1.0,
            entry = 100.0,
            stop = 90.0,
            quoteToUsdt = 1.0
        )
        assertEquals(1.0, quantity, 0.000001)
    }

    @Test
    fun quantityReducesToCoverRoundTripFeesAndAdverseStopSlippage() {
        val quantity = calculateDemoQuantity(
            balanceUsdt = 1000.0,
            riskPercent = 1.0,
            entry = 100.1,
            stop = 90.0,
            quoteToUsdt = 1.0,
            feePercent = 0.1,
            slippagePercent = 0.05
        )
        assertEquals(0.9675807241, quantity, 0.0000001)
        assertEquals(0.0, calculateDemoQuantity(1000.0, 1.0, 100.0, 90.0, 1.0, 1.1, 0.05), 0.0)
    }

    @Test
    fun quantityNeverExceedsOneTimesEquityExposure() {
        val quantity = calculateDemoQuantity(
            balanceUsdt = 1000.0,
            riskPercent = 3.0,
            entry = 100.0,
            stop = 99.9,
            quoteToUsdt = 1.0
        )
        assertEquals(10.0, quantity, 0.000001)
        assertTrue(quantity * 100.0 <= 1000.0)
    }

    @Test
    fun rebaseKeepsStopAndTargetOnCorrectSidesForLongAndShort() {
        val long = rebaseSignal(Signal("LONG", 80, 100.0, 20.0, 180.0, ""), 10.0)
        assertEquals(10.0, long.entry, 0.000001)
        assertTrue(long.stop > 0.0 && long.stop < long.entry && long.target > long.entry)

        val short = rebaseSignal(Signal("SHORT", 80, 100.0, 180.0, 20.0, ""), 10.0)
        assertEquals(10.0, short.entry, 0.000001)
        assertTrue(short.stop > short.entry && short.target > 0.0 && short.target < short.entry)
    }

    @Test
    fun longTradeUsesStopWhenBothLevelsTouchInSameCandle() {
        val position = DemoPosition("BTCUSDT", "LONG", 100.0, 90.0, 120.0, 1.0, openedAtMillis = 1L)
        val candle = Candle(60L, 100.0, 125.0, 85.0, 110.0, 10.0)
        assertEquals(90.0, resolveDemoExitPrice(position, null, false, listOf(candle))!!, 0.000001)
    }

    @Test
    fun shortTradeStopIsDetectedAndGapUsesWorseOpen() {
        val position = DemoPosition("BTCUSDT", "SHORT", 100.0, 110.0, 80.0, 1.0, openedAtMillis = 1L)
        val candle = Candle(60L, 120.0, 130.0, 95.0, 105.0, 10.0)
        assertEquals(120.0, resolveDemoExitPrice(position, null, false, listOf(candle))!!, 0.000001)
    }

    @Test
    fun earliestCompletedCandleDeterminesExit() {
        val position = DemoPosition("BTCUSDT", "LONG", 100.0, 90.0, 120.0, 1.0, openedAtMillis = 1L)
        val targetFirst = Candle(60L, 100.0, 125.0, 95.0, 120.0, 10.0)
        val stopLater = Candle(120L, 100.0, 115.0, 85.0, 90.0, 10.0)
        assertEquals(120.0, resolveDemoExitPrice(position, null, false, listOf(targetFirst, stopLater))!!, 0.000001)
    }

    @Test
    fun staleTickerCannotTriggerAnExit() {
        val position = DemoPosition("BTCUSDT", "LONG", 100.0, 90.0, 120.0, 1.0, openedAtMillis = 1L)
        assertEquals(null, resolveDemoExitPrice(position, 85.0, false, emptyList()))
        assertEquals(85.0, resolveDemoExitPrice(position, 85.0, true, emptyList())!!, 0.000001)
    }

    @Test
    fun onlyTimeConfirmedCandlesAreUsedForSignals() {
        val completed = Candle(60L, 10.0, 12.0, 9.0, 11.0, 100.0)
        val forming = Candle(120L, 11.0, 13.0, 10.0, 12.0, 80.0)
        assertEquals(listOf(completed), closedCandles(listOf(completed, forming), 1L, 150L))
        assertEquals(listOf(completed, forming), closedCandles(listOf(completed, forming), 1L, 180L))
    }

    @Test
    fun longSettlementAppliesAdverseSlippageAndRoundTripFees() {
        val position = DemoPosition("BTCUSDT", "LONG", 100.0, 90.0, 120.0, 2.0)
        val result = calculateDemoSettlement(position, 110.0, 0.1, 0.5, 1.0)
        assertEquals(109.45, result.exitPrice, 0.000001)
        assertEquals(18.9, result.grossPnlUsdt, 0.000001)
        assertEquals(0.4189, result.feeUsdt, 0.000001)
        assertEquals(18.4811, result.netPnlUsdt, 0.000001)
    }

    @Test
    fun shortSettlementMovesExitAgainstTrader() {
        val position = DemoPosition("BTCUSDT", "SHORT", 100.0, 110.0, 80.0, 1.0)
        val result = calculateDemoSettlement(position, 90.0, 0.0, 1.0, 1.0)
        assertEquals(90.9, result.exitPrice, 0.000001)
        assertEquals(9.1, result.netPnlUsdt, 0.000001)
    }

    @Test
    fun entrySlippageWorsensFillAndKeepsStrategyExitLevelsFixed() {
        val long = applyEntrySlippage(Signal("LONG", 80, 100.0, 90.0, 120.0, ""), 0.1)!!
        assertEquals(100.1, long.entry, 0.000001)
        assertEquals(90.0, long.stop, 0.000001)
        assertEquals(120.0, long.target, 0.000001)

        val short = applyEntrySlippage(Signal("SHORT", 80, 100.0, 110.0, 80.0, ""), 0.1)!!
        assertEquals(99.9, short.entry, 0.000001)
        assertEquals(110.0, short.stop, 0.000001)
        assertEquals(80.0, short.target, 0.000001)
    }

    @Test
    fun invalidOrAlreadyCrossedEntrySlippageRejectsTrade() {
        val signal = Signal("SHORT", 80, 100.0, 110.0, 80.0, "")
        assertEquals(null, applyEntrySlippage(signal, Double.NaN))
        assertEquals(null, applyEntrySlippage(signal, 6.0))
        val long = Signal("LONG", 80, 100.0, 90.0, 100.05, "")
        assertEquals(null, applyEntrySlippage(long, 0.1))
    }

    @Test
    fun candlePagingCursorDoesNotSkipFormingCandle() {
        val completed = Candle(60L, 10.0, 12.0, 9.0, 11.0, 100.0)
        val forming = Candle(120L, 11.0, 13.0, 10.0, 12.0, 80.0)
        val closed = closedCandles(listOf(completed, forming), 1L, 150L)
        assertEquals(listOf(completed), closed)
        assertEquals(120L, nextCompletedCandleCursor(60L, closed))
        assertEquals(60L, nextCompletedCandleCursor(60L, emptyList()))
    }

    @Test
    fun websocketCandleUpdateReplacesOlderRestCopy() {
        val old = Candle(60L, 100.0, 105.0, 99.0, 102.0, 10.0)
        val updated = Candle(60L, 100.0, 108.0, 99.0, 107.0, 15.0)
        val next = Candle(120L, 107.0, 109.0, 106.0, 108.0, 5.0)
        assertEquals(listOf(updated, next), mergeCandles(listOf(old), listOf(updated, next)))
    }

    @Test
    fun learnerValidationUsesBalancedAccuracyAcrossBothOutcomes() {
        assertEquals(1.0, balancedClassificationAccuracy(listOf(0.9 to true, 0.1 to false)), 0.000001)
        assertEquals(0.5, balancedClassificationAccuracy(listOf(
            0.9 to true, 0.1 to true, 0.9 to false, 0.1 to false
        )), 0.000001)
        assertEquals(0.0, balancedClassificationAccuracy(listOf(0.9 to true, 0.8 to true)), 0.0)
    }

    @Test
    fun learnerRequiresEnoughTrainingAndRecentValidationAccuracy() {
        assertEquals(false, learnerMayInfluence(100, 19, 0.90))
        assertEquals(false, learnerMayInfluence(29, 50, 0.90))
        assertEquals(false, learnerMayInfluence(50, 30, 0.54))
        assertEquals(true, learnerMayInfluence(30, 20, 0.55))
        assertEquals(false, learnerMayInfluence(50, 30, Double.NaN))
    }

    @Test
    fun candleValidationRejectsNonPositiveCloseAndMalformedOhlcOrVolume() {
        val valid = Candle(60L, 10.0, 12.0, 9.0, 11.0, 100.0)
        assertTrue(isValidCandle(valid))
        assertEquals(false, isValidCandle(valid.copy(close = 0.0)))
        assertEquals(false, isValidCandle(valid.copy(low = -1.0)))
        assertEquals(false, isValidCandle(valid.copy(high = 8.0)))
        assertEquals(false, isValidCandle(valid.copy(volume = Double.NaN)))
        assertEquals(false, isValidCandle(valid.copy(volume = -1.0)))
    }

    @Test
    fun persistedDemoPositionRejectsInvalidTimestampAndPrediction() {
        val valid = DemoPosition(
            "BTCUSDT", "LONG", 100.0, 90.0, 120.0, 1.0,
            openedAtMillis = 1_700_000_000_000L, modelPrediction = 0.7
        )
        assertTrue(isValidDemoPosition(valid))
        assertEquals(false, isValidDemoPosition(valid.copy(openedAtMillis = 0L)))
        assertEquals(false, isValidDemoPosition(valid.copy(modelPrediction = Double.NaN)))
        assertEquals(false, isValidDemoPosition(valid.copy(modelPrediction = 1.1)))
        assertEquals(false, isValidDemoPosition(valid.copy(features = listOf(1.0, 2.0))))
    }

    @Test
    fun invalidConversionPreventsTradeSizing() {
        assertEquals(0.0, calculateDemoQuantity(1000.0, 1.0, 100.0, 90.0, 0.0), 0.0)
    }
}
